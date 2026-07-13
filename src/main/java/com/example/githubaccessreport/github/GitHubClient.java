package com.example.githubaccessreport.github;

import com.example.githubaccessreport.dto.CollaboratorSummary;
import com.example.githubaccessreport.dto.OutsideCollaborator;
import com.example.githubaccessreport.dto.RepoSummary;
import com.example.githubaccessreport.exception.GitHubApiException;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.util.UriComponentsBuilder;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.util.retry.Retry;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Thin, typed wrapper around the subset of the GitHub REST API this service
 * needs. Handles pagination (via the Link response header) and retries with
 * backoff on rate limiting / transient failures, so callers just get a
 * complete Flux of results.
 */
@Component
public class GitHubClient {

    private static final String GITHUB_API_BASE = "https://api.github.com";
    private static final Pattern NEXT_LINK_PATTERN = Pattern.compile("<([^>]+)>;\\s*rel=\"next\"");

    private final WebClient webClient;

    public GitHubClient(WebClient gitHubWebClient) {
        this.webClient = gitHubWebClient;
    }

    /** All repositories in the organization (public, private, forks, archived — everything). */
    public Flux<RepoSummary> listOrgRepositories(String org) {
        URI uri = UriComponentsBuilder.fromUriString(GITHUB_API_BASE + "/orgs/{org}/repos")
            .queryParam("per_page", 100)
            .queryParam("type", "all")
            .buildAndExpand(org)
            .toUri();
        return paginate(uri, new ParameterizedTypeReference<List<RepoSummary>>() {
        });
    }

    /**
     * Everyone with access to the repo — direct, via team, or via org
     * ownership — with their effective permission level.
     */
    public Flux<CollaboratorSummary> listRepoCollaborators(String owner, String repo) {
        URI uri = UriComponentsBuilder.fromUriString(GITHUB_API_BASE + "/repos/{owner}/{repo}/collaborators")
            .queryParam("affiliation", "all")
            .queryParam("per_page", 100)
            .buildAndExpand(owner, repo)
            .toUri();
        return paginate(uri, new ParameterizedTypeReference<List<CollaboratorSummary>>() {
        });
    }

    /** Users with repo access who are not members of the organization. */
    public Flux<OutsideCollaborator> listOutsideCollaborators(String org) {
        URI uri = UriComponentsBuilder.fromUriString(GITHUB_API_BASE + "/orgs/{org}/outside_collaborators")
            .queryParam("per_page", 100)
            .buildAndExpand(org)
            .toUri();
        return paginate(uri, new ParameterizedTypeReference<List<OutsideCollaborator>>() {
        });
    }

    private <T> Flux<T> paginate(URI initialUri, ParameterizedTypeReference<List<T>> typeRef) {
        return fetchPage(initialUri, typeRef)
            .expand(entity -> {
                String next = extractNextLink(entity.getHeaders());
                return next != null ? fetchPage(URI.create(next), typeRef) : Mono.empty();
            })
            .flatMapIterable(entity -> entity.getBody() != null ? entity.getBody() : List.<T>of());
    }

    private <T> Mono<ResponseEntity<List<T>>> fetchPage(URI uri, ParameterizedTypeReference<List<T>> typeRef) {
        return webClient.get()
            .uri(uri)
            .retrieve()
            .onStatus(HttpStatusCode::isError, this::toGitHubApiException)
            .toEntity(typeRef)
            .retryWhen(retrySpec());
    }

    private Mono<Throwable> toGitHubApiException(ClientResponse response) {
        return response.bodyToMono(String.class)
            .defaultIfEmpty("")
            .map(body -> new GitHubApiException(response.statusCode().value(), body, response.headers().asHttpHeaders()));
    }

    private Retry retrySpec() {
        return Retry.backoff(3, Duration.ofSeconds(1))
            .maxBackoff(Duration.ofSeconds(20))
            .jitter(0.5)
            .filter(this::isRetryable);
    }

    private boolean isRetryable(Throwable throwable) {
        if (!(throwable instanceof GitHubApiException gitHubError)) {
            return false;
        }
        int status = gitHubError.getStatusCode();
        // 403 covers both "insufficient scope" (not retryable) and secondary
        // rate limiting (retryable); GitHub distinguishes these in the body,
        // but treating 403/429/5xx as retryable and capping at 3 attempts
        // keeps this robust without brittle string-matching on the message.
        return status == 403 || status == 429 || status >= 500;
    }

    private String extractNextLink(HttpHeaders headers) {
        String linkHeader = headers.getFirst(HttpHeaders.LINK);
        if (linkHeader == null) {
            return null;
        }
        for (String part : linkHeader.split(",")) {
            Matcher matcher = NEXT_LINK_PATTERN.matcher(part.trim());
            if (matcher.find()) {
                return matcher.group(1);
            }
        }
        return null;
    }
}
