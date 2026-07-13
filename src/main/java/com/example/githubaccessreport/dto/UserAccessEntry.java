package com.example.githubaccessreport.dto;

import java.util.List;

/** A single user and every repository they can access within the org. */
public record UserAccessEntry(
    String login,
    long id,
    String avatarUrl,
    boolean siteAdmin,
    int repositoryCount,
    List<RepositoryAccess> repositories
) {
}
