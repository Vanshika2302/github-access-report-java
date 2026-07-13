package com.example.githubaccessreport.service;

import com.example.githubaccessreport.config.AppProperties;
import com.example.githubaccessreport.dto.*;
import com.example.githubaccessreport.exception.GitHubApiException;
import com.example.githubaccessreport.exception.GitHubErrors;
import com.example.githubaccessreport.github.GitHubClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

@Service
public class AccessReportService {

    private static final Logger log = LoggerFactory.getLogger(AccessReportService.class);

    private final GitHubClient gitHubClient;
    private final Duration cacheTtl;
    private final int collaboratorConcurrency;

    /** One cached, TTL-bounded, replayable Mono per organization. Reactor's Mono#cache
     *  gives us both "don't regenerate within the TTL" and "concurrent callers share the
     *  same in-flight generation" for free. */
    private final ConcurrentHashMap<String, Mono<AccessReport>> cache = new ConcurrentHashMap<>();

    public AccessReportService(GitHubClient gitHubClient, AppProperties appProperties) {
        this.gitHubClient = gitHubClient;
        this.cacheTtl = Duration.ofSeconds(appProperties.getCacheTtlSeconds());
        this.collaboratorConcurrency = appProperties.getCollaboratorConcurrency();
    }

    /**
     * Returns the access report for an organization, using the in-memory
     * cache when available and not force-refreshed.
     */
    public Mono<AccessReport> getReport(String org, boolean forceRefresh) {
        String key = org.toLowerCase(Locale.ROOT);

        if (forceRefresh) {
            Mono<AccessReport> fresh = buildCachedMono(org, key);
            cache.put(key, fresh);
            return fresh;
        }

        AtomicBoolean wasAlreadyCached = new AtomicBoolean(true);
        Mono<AccessReport> mono = cache.computeIfAbsent(key, k -> {
            wasAlreadyCached.set(false);
            return buildCachedMono(org, key);
        });

        return mono.map(report -> report.withFromCache(wasAlreadyCached.get()));
    }

    public void invalidate(String org) {
        cache.remove(org.toLowerCase(Locale.ROOT));
    }

    private Mono<AccessReport> buildCachedMono(String org, String cacheKey) {
        return generateReport(org)
            .cache(cacheTtl)
            .doOnError(e -> cache.remove(cacheKey)); // don't let a failure poison the cache for the full TTL
    }

    private Mono<AccessReport> generateReport(String org) {
        Instant startedAt = Instant.now();

        // Listing repos is foundational: if it fails, the whole report should fail with
        // an accurate status code (404 org not found, 401 bad credentials, etc.) rather
        // than a generic 500, so we map the raw GitHub error explicitly here.
        Mono<List<RepoSummary>> reposMono = gitHubClient.listOrgRepositories(org)
            .collectList()
            .onErrorMap(GitHubApiException.class, GitHubErrors::map);

        Mono<Set<String>> outsideCollaboratorLoginsMono = gitHubClient.listOutsideCollaborators(org)
            .map(OutsideCollaborator::login)
            .collect(Collectors.toSet())
            .onErrorResume(e -> {
                log.error("Failed to fetch outside collaborators for org {}; affiliation labels may be less precise: {}",
                    org, e.getMessage());
                return Mono.just(Set.<String>of());
            });

        return Mono.zip(reposMono, outsideCollaboratorLoginsMono)
            .flatMap(tuple -> {
                List<RepoSummary> repos = tuple.getT1();
                Set<String> outsideLogins = tuple.getT2();
                log.info("Fetched {} repositories for org {}", repos.size(), org);

                return Flux.fromIterable(repos)
                    .flatMap(repo -> fetchRepoAccessData(repo, outsideLogins), collaboratorConcurrency)
                    .collectList()
                    .map(repoAccessDataList -> aggregate(org, repoAccessDataList, startedAt));
            });
    }

    /** Fetches collaborators for one repo; a failure here is logged and treated as "no
     *  visible collaborators" rather than aborting the entire report generation. */
    private Mono<RepoAccessData> fetchRepoAccessData(RepoSummary repo, Set<String> outsideLogins) {
        return gitHubClient.listRepoCollaborators(repo.owner().login(), repo.name())
            .collectList()
            .map(collaborators -> new RepoAccessData(repo, collaborators))
            .onErrorResume(e -> {
                log.error("Failed to fetch collaborators for repository {}, skipping it: {}",
                    repo.fullName(), e.getMessage());
                return Mono.just(new RepoAccessData(repo, List.of()));
            })
            .map(data -> withComputedAccess(data, outsideLogins));
    }

    private RepoAccessData withComputedAccess(RepoAccessData data, Set<String> outsideLogins) {
        List<ComputedAccess> computed = data.collaborators().stream()
            .map(collaborator -> new ComputedAccess(collaborator, toRepositoryAccess(data.repo(), collaborator, outsideLogins)))
            .toList();
        return data.withComputed(computed);
    }

    private AccessReport aggregate(String org, List<RepoAccessData> repoAccessDataList, Instant startedAt) {
        Map<String, UserAccumulator> usersByLogin = new LinkedHashMap<>();
        List<RepositoryAccessEntry> repositoryEntries = new ArrayList<>(repoAccessDataList.size());

        for (RepoAccessData data : repoAccessDataList) {
            List<RepositoryAccessEntry.CollaboratorRef> refs = new ArrayList<>(data.computed().size());

            for (ComputedAccess ca : data.computed()) {
                CollaboratorSummary collaborator = ca.collaborator();
                RepositoryAccess access = ca.access();

                refs.add(new RepositoryAccessEntry.CollaboratorRef(
                    collaborator.login(), collaborator.id(), access.role(), access.affiliation()
                ));

                usersByLogin
                    .computeIfAbsent(collaborator.login(), k -> new UserAccumulator(collaborator))
                    .repositories.add(access);
            }

            repositoryEntries.add(new RepositoryAccessEntry(
                data.repo().name(),
                data.repo().fullName(),
                data.repo().isPrivate(),
                data.repo().archived(),
                refs.size(),
                refs
            ));
        }

        List<UserAccessEntry> users = usersByLogin.values().stream()
            .map(UserAccumulator::toEntry)
            .sorted(Comparator.comparing(UserAccessEntry::login, String.CASE_INSENSITIVE_ORDER))
            .toList();

        repositoryEntries.sort(Comparator.comparing(RepositoryAccessEntry::name, String.CASE_INSENSITIVE_ORDER));

        AccessReport report = new AccessReport(
            org,
            Instant.now(),
            false,
            new AccessReport.Summary(repositoryEntries.size(), users.size()),
            users,
            repositoryEntries
        );

        log.info("Generated access report for org {}: {} repositories, {} users ({} ms)",
            org, report.summary().totalRepositories(), report.summary().totalUsers(),
            Duration.between(startedAt, Instant.now()).toMillis());

        return report;
    }

    private RepositoryAccess toRepositoryAccess(RepoSummary repo, CollaboratorSummary collaborator, Set<String> outsideLogins) {
        PermissionsDto permissions = collaborator.permissions() != null ? collaborator.permissions() : PermissionsDto.NONE;
        String role = collaborator.roleName() != null ? collaborator.roleName() : derivePermissionLabel(permissions);
        RepositoryAccess.Affiliation affiliation = outsideLogins.contains(collaborator.login())
            ? RepositoryAccess.Affiliation.OUTSIDE
            : RepositoryAccess.Affiliation.ORGANIZATION_MEMBER;

        return new RepositoryAccess(
            repo.name(), repo.fullName(), repo.isPrivate(), repo.archived(), role, permissions, affiliation
        );
    }

    private String derivePermissionLabel(PermissionsDto permissions) {
        if (permissions.admin()) return "admin";
        if (permissions.maintain()) return "maintain";
        if (permissions.push()) return "write";
        if (permissions.triage()) return "triage";
        if (permissions.pull()) return "read";
        return "none";
    }

    /** Intermediate, mutable accumulator used only during aggregation. */
    private static final class UserAccumulator {
        final CollaboratorSummary collaborator;
        final List<RepositoryAccess> repositories = new ArrayList<>();

        UserAccumulator(CollaboratorSummary collaborator) {
            this.collaborator = collaborator;
        }

        UserAccessEntry toEntry() {
            List<RepositoryAccess> sorted = repositories.stream()
                .sorted(Comparator.comparing(RepositoryAccess::repository, String.CASE_INSENSITIVE_ORDER))
                .toList();
            return new UserAccessEntry(
                collaborator.login(), collaborator.id(), collaborator.avatarUrl(),
                collaborator.siteAdmin(), sorted.size(), sorted
            );
        }
    }

    private record ComputedAccess(CollaboratorSummary collaborator, RepositoryAccess access) {
    }

    private record RepoAccessData(RepoSummary repo, List<CollaboratorSummary> collaborators, List<ComputedAccess> computed) {
        RepoAccessData(RepoSummary repo, List<CollaboratorSummary> collaborators) {
            this(repo, collaborators, List.of());
        }

        RepoAccessData withComputed(List<ComputedAccess> computed) {
            return new RepoAccessData(repo, collaborators, computed);
        }
    }
}
