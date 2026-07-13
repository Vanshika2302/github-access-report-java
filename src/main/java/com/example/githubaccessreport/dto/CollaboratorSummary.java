package com.example.githubaccessreport.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/** Shape of a collaborator entry from GET /repos/{owner}/{repo}/collaborators. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CollaboratorSummary(
    String login,
    long id,
    @JsonProperty("avatar_url") String avatarUrl,
    @JsonProperty("site_admin") boolean siteAdmin,
    @JsonProperty("role_name") String roleName,
    PermissionsDto permissions
) {
}
