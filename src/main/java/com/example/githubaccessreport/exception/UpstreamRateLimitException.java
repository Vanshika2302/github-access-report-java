package com.example.githubaccessreport.exception;

import org.springframework.http.HttpStatus;

public class UpstreamRateLimitException extends AppException {
    public UpstreamRateLimitException(Long retryAfterSeconds) {
        super(
            "GitHub API rate limit exceeded, please retry later",
            HttpStatus.SERVICE_UNAVAILABLE,
            retryAfterSeconds != null ? java.util.Map.of("retryAfterSeconds", retryAfterSeconds) : null
        );
    }
}
