package com.example.githubaccessreport.github;

import reactor.core.publisher.Mono;

/** Supplies a bearer token to authenticate requests to the GitHub API. */
public interface GitHubAuthProvider {
    Mono<String> getToken();
}
