package com.example.githubaccessreport.exception;

import org.springframework.http.HttpStatus;

/** Base class for errors that should be surfaced to API callers with a specific status code. */
public class AppException extends RuntimeException {

    private final HttpStatus statusCode;
    private final Object details;

    public AppException(String message, HttpStatus statusCode) {
        this(message, statusCode, null);
    }

    public AppException(String message, HttpStatus statusCode, Object details) {
        super(message);
        this.statusCode = statusCode;
        this.details = details;
    }

    public HttpStatus getStatusCode() {
        return statusCode;
    }

    public Object getDetails() {
        return details;
    }
}
