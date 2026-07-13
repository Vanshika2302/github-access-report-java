package com.example.githubaccessreport.github;

import reactor.core.publisher.Mono;

/** Auth provider backed by a static Personal Access Token (classic or fine-grained). */
public class TokenAuthProvider implements GitHubAuthProvider {

    private final String token;

    public TokenAuthProvider(String token) {
        this.token = token;
    }

    @Override
    public Mono<String> getToken() {
        return Mono.just(token);
    }
}
