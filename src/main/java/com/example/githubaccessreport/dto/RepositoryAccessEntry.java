package com.example.githubaccessreport.dto;

import java.util.List;

/** A single repository and every user that can access it. */
public record RepositoryAccessEntry(
    String name,
    String fullName,
    boolean isPrivate,
    boolean archived,
    int collaboratorCount,
    List<CollaboratorRef> collaborators
) {
    public record CollaboratorRef(String login, long id, String role, RepositoryAccess.Affiliation affiliation) {
    }
}
