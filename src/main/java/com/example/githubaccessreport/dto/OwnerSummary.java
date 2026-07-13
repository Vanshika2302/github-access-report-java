package com.example.githubaccessreport.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** Shape of the "owner" object nested in GitHub's repository JSON. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record OwnerSummary(String login) {
}
