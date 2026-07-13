package com.example.githubaccessreport.dto;

/** A single user's access to a single repository. */
public record RepositoryAccess(
    String repository,
    String fullName,
    boolean isPrivate,
    boolean archived,
    String role,
    PermissionsDto permissions,
    Affiliation affiliation
) {
    public enum Affiliation {
        OUTSIDE("outside"),
        ORGANIZATION_MEMBER("organization_member");

        private final String jsonValue;

        Affiliation(String jsonValue) {
            this.jsonValue = jsonValue;
        }

        @com.fasterxml.jackson.annotation.JsonValue
        public String jsonValue() {
            return jsonValue;
        }
    }
}
