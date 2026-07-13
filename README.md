# GitHub Access Report

A Spring Boot application that generates an aggregated access report for a GitHub organization by mapping users to the repositories they can access.

## Features

- Authenticate with GitHub using a Personal Access Token
- Retrieve repositories for a GitHub organization
- Retrieve repository collaborators
- Generate an aggregated user-to-repository access report
- REST API returning JSON responses
- Health check endpoint
- Global exception handling

## Tech Stack

- Java 17
- Spring Boot 3.3.4
- Spring WebFlux (WebClient)
- Maven
- GitHub REST API

---

## Project Structure

```
src/main/java
├── config
├── controller
├── dto
├── exception
├── github
├── model
├── service
└── GithubAccessReportApplication.java
```

---

## Prerequisites

- Java 17
- Maven 3.9+
- GitHub Personal Access Token

---

## Authentication

Set the following environment variables before running the application:

```text
GITHUB_AUTH_TYPE=token
GITHUB_TOKEN=<your_personal_access_token>
```

### Required GitHub Token Scopes

- `read:org`
- `repo` (required only if private repositories should be included)

---

## Running the Application

Clone the repository:

```bash
git clone <repository-url>
cd github-access-report-java
```

Run the application:

```bash
mvn spring-boot:run
```

The application starts on:

```
http://localhost:3000
```

---

## API Endpoints

### Health Check

```
GET /health
```

Example:

```
http://localhost:3000/health
```

---

### Generate Access Report

```
GET /api/orgs/{organization}/access-report
```

Example:

```
http://localhost:3000/api/orgs/my-organization/access-report
```

Response Example

```json
{
  "users": [
    {
      "username": "alice",
      "repositories": [
        "repo-one",
        "repo-two"
      ]
    }
  ]
}
```

---

## Design Decisions

- Uses Spring WebFlux's `WebClient` for efficient GitHub API communication.
- Separates controller, service, and GitHub client responsibilities.
- Centralized exception handling.
- Designed to minimize unnecessary API calls where possible.

---

## Assumptions

- A valid GitHub Personal Access Token is required.
- The authenticated user must have permission to access the target organization.
- Access reports for organizations such as Microsoft or Google cannot be generated unless the authenticated user has the required GitHub permissions.

---

## Future Improvements

- GitHub API pagination support
- GitHub API rate-limit handling
- Caching
- Parallel GitHub API requests for large organizations
- Unit and integration tests
- Docker support

---

## Author

**Vanshika Srivastava**