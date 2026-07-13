package com.example.githubaccessreport.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** Shape of an entry from GET /orgs/{org}/outside_collaborators. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record OutsideCollaborator(String login) {
}
