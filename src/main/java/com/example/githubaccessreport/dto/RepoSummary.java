package com.example.githubaccessreport.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/** Minimal shape of a GitHub repository, as returned by GET /orgs/{org}/repos. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record RepoSummary(
    String name,
    @JsonProperty("full_name") String fullName,
    @JsonProperty("private") boolean isPrivate,
    boolean archived,
    OwnerSummary owner
) {
}
