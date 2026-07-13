package com.example.githubaccessreport.dto;

import java.time.Instant;
import java.util.List;

/** The full aggregated report returned by the API. */
public record AccessReport(
    String organization,
    Instant generatedAt,
    boolean fromCache,
    Summary summary,
    List<UserAccessEntry> users,
    List<RepositoryAccessEntry> repositories
) {
    public record Summary(int totalRepositories, int totalUsers) {
    }

    /** Returns a copy of this report with a different fromCache flag, since records are immutable. */
    public AccessReport withFromCache(boolean newFromCache) {
        return new AccessReport(organization, generatedAt, newFromCache, summary, users, repositories);
    }
}
