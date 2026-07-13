# GitHub Access Report Service (Java / Spring Boot)

A service that authenticates with GitHub, inspects an organization's repositories, and
generates a report mapping **users → repositories they can access** (and the reverse:
**repositories → users with access**), exposed over a small JSON API.

Built with Java 21, Spring Boot 3 (WebFlux/Reactor), and the GitHub REST API.

> This is a Java/Spring Boot rewrite of the same service. If you were given a Node.js
> version earlier in this conversation, this replaces it — same API shape and behavior,
> different runtime.

## Table of contents

- [How it works](#how-it-works)
- [Running the project](#running-the-project)
- [Authentication configuration](#authentication-configuration)
- [Calling the API](#calling-the-api)
- [Design decisions & assumptions](#design-decisions--assumptions)
- [Scaling & efficiency notes](#scaling--efficiency-notes)
- [Error handling](#error-handling)
- [Project structure](#project-structure)
- [A note on how this was built](#a-note-on-how-this-was-built)

## How it works

1. The service authenticates to GitHub using either a Personal Access Token or a
   GitHub App installation token (see below).
2. It calls `GET /orgs/{org}/repos` (paginated) to list every repository in the org.
3. For each repository, it calls `GET /repos/{owner}/{repo}/collaborators?affiliation=all`
   (paginated), which returns everyone with access to that repo — whether they got it
   directly, through a team, or through org ownership — along with their effective
   permission level.
4. It also calls `GET /orgs/{org}/outside_collaborators` once, so each user can be
   correctly labeled as an `outside` collaborator or an `organization_member`.
5. Results are aggregated in memory into a user-centric view and a repository-centric
   view, cached for a configurable TTL, and served as JSON.

## Running the project

Prerequisites: **JDK 21+** and **Maven 3.9+** (or use the included approach below with
your IDE, which works too).

```bash
git clone <this-repo-url>
cd github-access-report-java
cp .env.example .env
# edit .env and set at least GITHUB_TOKEN (see Authentication section below)

set -a && source .env && set +a
mvn spring-boot:run
```

Or build a jar and run it directly:

```bash
mvn clean package
java -jar target/github-access-report-1.0.0.jar
```

The server starts on `http://localhost:3000` by default (`PORT` in `.env`).

Check it's alive:

```bash
curl http://localhost:3000/health
# {"status":"ok"}
```

### Running with Docker (optional)

```dockerfile
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY target/github-access-report-1.0.0.jar app.jar
EXPOSE 3000
ENTRYPOINT ["java", "-jar", "app.jar"]
```

Run `mvn clean package` first, then `docker build` and pass your env vars with `-e` or
an env file.

## Authentication configuration

GitHub authentication is controlled by `GITHUB_AUTH_TYPE`, and supports two mechanisms.

### Option A — Personal Access Token (`GITHUB_AUTH_TYPE=token`)

Simplest option, good for development or small orgs.

```env
GITHUB_AUTH_TYPE=token
GITHUB_TOKEN=ghp_xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx
```

The token needs:
- `read:org` — to list org repositories and outside collaborators
- `repo` — only required if the org has private repositories you want in the report

### Option B — GitHub App (`GITHUB_AUTH_TYPE=app`) — recommended for production

A GitHub App installation token is scoped to exactly the org/repos it's installed on,
isn't tied to a personal account, and gets a materially higher API rate limit than a
PAT (which matters at this project's target scale — see
[Scaling notes](#scaling--efficiency-notes)).

1. Create a GitHub App on the organization with these **repository permissions**:
   - Administration: Read-only (required to read collaborators & their permissions)
   - Metadata: Read-only
   and this **organization permission**:
   - Members: Read-only
2. Install the App on the organization.
3. Generate a private key for the App (downloads a `.pem` file in PKCS#1 format).
4. **Convert it to PKCS#8** (the service requires this format so it can load the key
   with the JDK's built-in `KeyFactory` without extra crypto dependencies):
   ```bash
   openssl pkcs8 -topk8 -inform PEM -outform PEM -in original.pem -out private-key.pem -nocrypt
   ```
5. Note the App ID and the Installation ID (visible in the installation's URL or via
   `GET /app/installations`).
6. Configure:

```env
GITHUB_AUTH_TYPE=app
GITHUB_APP_ID=123456
GITHUB_APP_INSTALLATION_ID=987654
GITHUB_APP_PRIVATE_KEY_PATH=./private-key.pem
# or, instead of a path, paste the PKCS#8 PEM inline with literal \n for newlines:
# GITHUB_APP_PRIVATE_KEY="-----BEGIN PRIVATE KEY-----\n...\n-----END PRIVATE KEY-----\n"
```

The service validates required auth configuration on startup (as a Spring bean
initialization failure) and fails fast with a clear error message if anything is
missing or misconfigured, rather than failing later on the first request.

### Protecting the API itself

The report contains sensitive access data, so you can optionally require callers to
send a shared secret:

```env
API_KEY=some-long-random-string
```

If `API_KEY` is set, every `/api/*` request must include header `x-api-key: <value>`,
or the service returns `401`. If `API_KEY` is left blank, this check is skipped
(convenient for local development, not recommended for anything internet-facing).

## Calling the API

All endpoints are under `/api` and return JSON.

### `GET /api/orgs/{org}/access-report`

Returns the full report: every user mapped to the repositories they can access, and
every repository mapped to the users who can access it.

```bash
curl -H "x-api-key: $API_KEY" http://localhost:3000/api/orgs/my-org/access-report
```

```jsonc
{
  "organization": "my-org",
  "generatedAt": "2026-07-11T07:19:00Z",
  "fromCache": false,
  "summary": { "totalRepositories": 128, "totalUsers": 1043 },
  "users": [
    {
      "login": "alice",
      "id": 12345,
      "avatarUrl": "https://avatars.githubusercontent.com/u/12345",
      "siteAdmin": false,
      "repositoryCount": 3,
      "repositories": [
        {
          "repository": "billing-service",
          "fullName": "my-org/billing-service",
          "private": true,
          "archived": false,
          "role": "admin",
          "permissions": { "admin": true, "maintain": true, "push": true, "triage": true, "pull": true },
          "affiliation": "organization_member"
        }
        // ...
      ]
    }
    // ...
  ],
  "repositories": [
    {
      "name": "billing-service",
      "fullName": "my-org/billing-service",
      "private": true,
      "archived": false,
      "collaboratorCount": 7,
      "collaborators": [
        { "login": "alice", "id": 12345, "role": "admin", "affiliation": "organization_member" }
        // ...
      ]
    }
    // ...
  ]
}
```

Add `?refresh=true` to bypass the cache and force GitHub to be re-queried:

```bash
curl "http://localhost:3000/api/orgs/my-org/access-report?refresh=true"
```

### `POST /api/orgs/{org}/access-report/refresh`

Explicitly invalidates the cache and regenerates the report. Same response shape as
above.

```bash
curl -X POST http://localhost:3000/api/orgs/my-org/access-report/refresh
```

### `GET /api/orgs/{org}/access-report/users/{login}`

Returns just one user's access.

```bash
curl http://localhost:3000/api/orgs/my-org/access-report/users/alice
```

### `GET /api/orgs/{org}/access-report/repositories/{repo}`

Returns just one repository's collaborators.

```bash
curl http://localhost:3000/api/orgs/my-org/access-report/repositories/billing-service
```

### `GET /health`

Unauthenticated liveness check, returns `{"status":"ok"}`.

## Design decisions & assumptions

- **Single source of truth for access**: `GET /repos/{owner}/{repo}/collaborators?affiliation=all`
  already resolves access granted directly, via team membership, and via org
  ownership into one list with an effective permission per user. This avoids a much
  more expensive approach of separately enumerating every team, its members, and its
  repo mappings, while still producing a complete and accurate answer to "who can
  access this repo."
- **Affiliation labeling**: GitHub's collaborators endpoint doesn't itself say whether
  a given collaborator is an org member or an outside collaborator, so the service
  separately fetches `GET /orgs/{org}/outside_collaborators` once per report and uses
  it to label each entry — far cheaper than trying to derive it per repo.
- **Permission label**: `role_name` (e.g. `admin`, `maintain`, `write`, `triage`,
  `read`, or a custom repository role name) is used as the primary "role" field
  because it's the most human-readable; the raw boolean permission matrix is also
  included for consumers that need it.
- **Archived and private repositories** are included by default (`type=all`) since an
  access report that silently omits them could be misleading; both are flagged on
  each repository/access entry so a consumer can filter them out if desired.
- **Partial failures don't fail the whole report**: if fetching collaborators for one
  repository fails (e.g. a transient error), that repository is logged and treated as
  having no visible collaborators rather than aborting the entire report generation.
  Failure listing the repos themselves does still surface as an error to the caller,
  mapped to an accurate HTTP status, since that's foundational to a correct report.
- **In-memory cache via `Mono#cache(Duration)`**: reports are cached per-organization
  for `CACHE_TTL_SECONDS` (default 5 minutes). This one Reactor operator gives both
  "don't regenerate within the TTL" and "concurrent callers awaiting the same
  in-flight generation share it" for free, without needing a separate distributed
  cache. Swap in Redis/Caffeine if you run multiple instances and want cache
  coherence across them.
- **API key is optional** rather than mandatory, so the service is easy to try out
  locally, but should be set for anything internet-facing given the sensitivity of an
  access report.
- **GitHub App private key must be PKCS#8**: the service loads the key with the JDK's
  built-in `java.security.KeyFactory` rather than pulling in a dedicated crypto/JWT
  library, keeping the dependency footprint to just `spring-boot-starter-webflux`.
  GitHub's downloaded App keys are PKCS#1 by default, so a one-time `openssl`
  conversion is required (documented above); the service also fails fast with an
  explicit message if it detects an unconverted PKCS#1 key.

## Scaling & efficiency notes

The brief calls out 100+ repositories and 1000+ users with access. The service is
built with that in mind:

- **Pagination is automatic**: every list call follows the `Link: rel="next"` header
  itself (100 items per page), accumulating a complete `Flux` of results — no manual
  page-juggling and no artificial caps.
- **Bounded concurrency, not sequential loops**: collaborators for all repositories are
  fetched in parallel via `Flux.flatMap(..., concurrency)`, capped at
  `COLLABORATOR_CONCURRENCY` (default 10) concurrent in-flight requests. This is far
  faster than fetching repos one at a time, while staying under GitHub's secondary
  rate limits.
- **Automatic rate-limit handling**: every paginated call is wrapped in
  `Retry.backoff(3, ...)` with jitter, retrying on `403`/`429`/`5xx` responses instead
  of failing the whole report on a transient rate-limit hit.
- **One org-level call, not one per repo**: outside-collaborator status is resolved
  with a single paginated call per report, not per repository, keeping the total call
  count close to `O(repos)` rather than `O(repos × extra lookups)`.
- **Cache-stampede protection comes for free**: `Mono#cache(Duration)` means if a
  report is already being generated for an org when a second request comes in, that
  caller subscribes to the same in-flight `Mono` instead of triggering a duplicate,
  redundant crawl of the same org.
- **Non-blocking end to end**: the whole pipeline (Spring WebFlux + WebClient +
  Reactor) is non-blocking, so a small thread pool can serve many concurrent report
  requests and in-flight GitHub calls without thread-per-request exhaustion.

Rough cost for an org with 100 repos and 1000 collaborators spread across them: ~100
repo-collaborator calls + 1 repos-list call + 1 outside-collaborators call, all
paginated and parallelized — comfortably inside GitHub's per-hour rate limit (5,000/hr
for a PAT, 15,000/hr for a GitHub App installation token) even with cache misses.

## Error handling

- Missing/invalid configuration (auth type, missing token, missing App key/PKCS#1 key)
  fails fast at application startup (Spring bean initialization) with a clear message,
  rather than surfacing confusingly on the first request.
- GitHub API errors are mapped to appropriate HTTP responses via `GitHubErrors`:
  - `404` — organization or resource not found
  - `401` — the configured token/App credentials were rejected
  - `403` — insufficient scope/permissions
  - `503` — GitHub rate limit exceeded after retries were exhausted
  - `502` — any other unexpected upstream failure
- A `@RestControllerAdvice` (`GlobalExceptionHandler`) centralizes error-to-JSON
  mapping for the whole app, so no controller method needs its own try/catch.
- Errors are logged with enough context (status, message) to debug without leaking
  internals to API callers.

## Project structure

```
src/main/java/com/example/githubaccessreport/
  GithubAccessReportApplication.java   # app entry point
  config/
    GitHubProperties.java              # github.* config binding
    AppProperties.java                 # app.* config binding
    WebClientConfig.java               # auth provider selection + WebClient bean
  github/
    GitHubAuthProvider.java            # auth strategy interface
    TokenAuthProvider.java             # PAT-backed implementation
    GitHubAppAuthProvider.java         # GitHub App JWT + installation token
    GitHubClient.java                  # typed GitHub REST calls, pagination, retry
  service/
    AccessReportService.java           # core aggregation logic + caching
  web/
    AccessReportController.java        # /api/orgs/{org}/access-report and friends
    HealthController.java              # /health
    ApiKeyWebFilter.java               # optional x-api-key gate
    GlobalExceptionHandler.java        # error -> JSON response mapping
  exception/
    AppException.java, NotFoundException.java, UnauthorizedException.java,
    UpstreamRateLimitException.java, GitHubApiException.java, GitHubErrors.java
  dto/
    RepoSummary.java, CollaboratorSummary.java, PermissionsDto.java,
    OutsideCollaborator.java, OwnerSummary.java   # GitHub API response shapes
    RepositoryAccess.java, UserAccessEntry.java,
    RepositoryAccessEntry.java, AccessReport.java # our own report shapes
src/main/resources/
  application.yml                      # env-var-driven configuration
```

## A note on how this was built

This code was written and carefully reviewed for correctness, but the sandbox it was
authored in has no network access to Maven Central, so `mvn compile`/`mvn test` could
not actually be run here to verify the build — unlike the equivalent Node.js version
built earlier in this conversation, which *was* installed, compiled, and
smoke-tested end-to-end in-sandbox. Please run `mvn clean verify` as your first step
after cloning; if anything doesn't compile, it's a good first thing to fix or to flag
back for a fix.

## Possible future extensions

- Persist historical reports (e.g. to Postgres/S3) to diff access over time and detect
  newly-granted or revoked permissions.
- Include team names each user's access came through, by additionally querying
  `GET /orgs/{org}/teams` and each team's repos/members — omitted here since the
  collaborators endpoint already gives a complete and correct answer without it, at
  much lower API cost.
- Webhook-driven cache invalidation (`repository`, `member`, `team` events) instead of
  a fixed TTL, so the report reflects changes near-instantly.
- Add integration tests using `spring-boot-starter-test` + `WireMock`/`MockWebServer`
  to stub GitHub API responses (the dependency is already in `pom.xml`, tests just
  weren't authored given the build-verification constraint noted above).
