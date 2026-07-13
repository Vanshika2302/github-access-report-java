package com.example.githubaccessreport.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** Raw boolean permission matrix GitHub returns for a collaborator on a repo. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record PermissionsDto(
    boolean admin,
    boolean maintain,
    boolean push,
    boolean triage,
    boolean pull
) {
    public static final PermissionsDto NONE = new PermissionsDto(false, false, false, false, false);
}
