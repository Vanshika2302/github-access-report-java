package com.example.githubaccessreport.config;

import com.example.githubaccessreport.github.GitHubAppAuthProvider;
import com.example.githubaccessreport.github.GitHubAuthProvider;
import com.example.githubaccessreport.github.TokenAuthProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.client.ClientRequest;
import org.springframework.web.reactive.function.client.ExchangeFilterFunction;
import org.springframework.web.reactive.function.client.WebClient;

@Configuration
public class WebClientConfig {

    @Bean
    public GitHubAuthProvider gitHubAuthProvider(GitHubProperties properties, WebClient.Builder webClientBuilder) {
        String authType = properties.getAuthType() == null ? "token" : properties.getAuthType().toLowerCase();

        if ("app".equals(authType)) {
            if (isBlank(properties.getApp().getId()) || isBlank(properties.getApp().getInstallationId())) {
                throw new IllegalStateException(
                    "GITHUB_AUTH_TYPE=app requires GITHUB_APP_ID and GITHUB_APP_INSTALLATION_ID to be set"
                );
            }
            return new GitHubAppAuthProvider(properties, webClientBuilder);
        }

        if ("token".equals(authType)) {
            if (isBlank(properties.getToken())) {
                throw new IllegalStateException("GITHUB_AUTH_TYPE=token requires GITHUB_TOKEN to be set");
            }
            return new TokenAuthProvider(properties.getToken());
        }

        throw new IllegalStateException(
            "Invalid GITHUB_AUTH_TYPE: \"" + properties.getAuthType() + "\". Expected \"token\" or \"app\"."
        );
    }

    @Bean
    public WebClient gitHubWebClient(WebClient.Builder builder, GitHubAuthProvider authProvider) {
        ExchangeFilterFunction authFilter = (request, next) ->
            authProvider.getToken()
                .map(token -> ClientRequest.from(request)
                    .header("Authorization", "Bearer " + token)
                    .build())
                .flatMap(next::exchange);

        return builder
            .baseUrl("https://api.github.com")
            .defaultHeader("Accept", "application/vnd.github+json")
            .defaultHeader("X-GitHub-Api-Version", "2022-11-28")
            .filter(authFilter)
            .build();
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
