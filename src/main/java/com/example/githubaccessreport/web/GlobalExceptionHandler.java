package com.example.githubaccessreport.web;

import com.example.githubaccessreport.exception.AppException;
import com.example.githubaccessreport.exception.GitHubApiException;
import com.example.githubaccessreport.exception.GitHubErrors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.LinkedHashMap;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(AppException.class)
    public ResponseEntity<Map<String, Object>> handleAppException(AppException e) {
        if (e.getStatusCode().is5xxServerError()) {
            log.error("Request failed: {}", e.getMessage(), e);
        } else {
            log.warn("Request rejected ({}): {}", e.getStatusCode().value(), e.getMessage());
        }

        Map<String, Object> error = new LinkedHashMap<>();
        error.put("message", e.getMessage());
        if (e.getDetails() != null) {
            error.put("details", e.getDetails());
        }

        return ResponseEntity.status(e.getStatusCode()).body(Map.of("error", error));
    }

    @ExceptionHandler(GitHubApiException.class)
    public ResponseEntity<Map<String, Object>> handleGitHubApiException(GitHubApiException e) {
        return handleAppException(GitHubErrors.map(e));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> handleUnexpected(Exception e) {
        log.error("Unexpected internal error", e);
        Map<String, Object> error = Map.of("message", "Unexpected internal error");
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("error", error));
    }
}
