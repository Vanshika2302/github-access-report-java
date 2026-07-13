package com.example.githubaccessreport.exception;

import org.springframework.http.HttpStatus;

public final class GitHubErrors {

    private GitHubErrors() {
    }

    public static AppException map(Throwable error) {
        if (!(error instanceof GitHubApiException gitHubError)) {
            return new AppException(
                error.getMessage() != null ? error.getMessage() : "Unexpected error while calling the GitHub API",
                HttpStatus.BAD_GATEWAY
            );
        }

        int status = gitHubError.getStatusCode();

        if (status == 404) {
            return new NotFoundException(
                "The requested GitHub resource was not found. Check the organization name and your access rights."
            );
        }
        if (status == 401) {
            return new UnauthorizedException(
                "GitHub rejected the configured credentials. Check your token/App configuration."
            );
        }
        if (status == 403 || status == 429) {
            String retryAfterHeader = gitHubError.getHeaders() != null
                ? gitHubError.getHeaders().getFirst("Retry-After")
                : null;
            Long retryAfter = null;
            if (retryAfterHeader != null) {
                try {
                    retryAfter = Long.parseLong(retryAfterHeader);
                } catch (NumberFormatException ignored) {
                    // fall through with retryAfter left null
                }
            }
            if (status == 429 || retryAfterHeader != null) {
                return new UpstreamRateLimitException(retryAfter);
            }
            return new AppException(
                "GitHub denied access to this resource. Verify the token/App has the required scopes/permissions.",
                HttpStatus.FORBIDDEN
            );
        }

        return new AppException(gitHubError.getMessage(), HttpStatus.BAD_GATEWAY);
    }
}
