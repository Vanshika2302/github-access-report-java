package com.example.githubaccessreport.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app")
public class AppProperties {

    /** Optional shared secret required via the x-api-key header. Blank disables the check. */
    private String apiKey;

    /** How long a generated report is cached in memory per organization. */
    private long cacheTtlSeconds = 300;

    /** How many repositories are processed concurrently when fetching collaborators. */
    private int collaboratorConcurrency = 10;

    public String getApiKey() {
        return apiKey;
    }

    public void setApiKey(String apiKey) {
        this.apiKey = apiKey;
    }

    public long getCacheTtlSeconds() {
        return cacheTtlSeconds;
    }

    public void setCacheTtlSeconds(long cacheTtlSeconds) {
        this.cacheTtlSeconds = cacheTtlSeconds;
    }

    public int getCollaboratorConcurrency() {
        return collaboratorConcurrency;
    }

    public void setCollaboratorConcurrency(int collaboratorConcurrency) {
        this.collaboratorConcurrency = collaboratorConcurrency;
    }
}
