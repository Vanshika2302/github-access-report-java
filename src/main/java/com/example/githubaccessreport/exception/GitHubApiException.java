package com.example.githubaccessreport.exception;

import org.springframework.http.HttpHeaders;

/** Raw error surfaced from a GitHub API HTTP response, before being mapped to an AppException. */
public class GitHubApiException extends RuntimeException {

    private final int statusCode;
    private final HttpHeaders headers;

    public GitHubApiException(int statusCode, String body, HttpHeaders headers) {
        super("GitHub API returned HTTP " + statusCode + (body != null && !body.isBlank() ? ": " + body : ""));
        this.statusCode = statusCode;
        this.headers = headers;
    }

    public int getStatusCode() {
        return statusCode;
    }

    public HttpHeaders getHeaders() {
        return headers;
    }
}
