package com.example.githubaccessreport.web;

import com.example.githubaccessreport.dto.AccessReport;
import com.example.githubaccessreport.dto.RepositoryAccessEntry;
import com.example.githubaccessreport.dto.UserAccessEntry;
import com.example.githubaccessreport.exception.NotFoundException;
import com.example.githubaccessreport.service.AccessReportService;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Mono;

import java.util.Map;

@RestController
@RequestMapping("/api/orgs/{org}/access-report")
public class AccessReportController {

    private final AccessReportService accessReportService;

    public AccessReportController(AccessReportService accessReportService) {
        this.accessReportService = accessReportService;
    }

    /**
     * Returns the full aggregated report: users -> repositories they can
     * access, and repositories -> users who can access them.
     */
    @GetMapping
    public Mono<AccessReport> getAccessReport(
        @PathVariable String org,
        @RequestParam(name = "refresh", required = false, defaultValue = "false") boolean refresh
    ) {
        return accessReportService.getReport(org, refresh);
    }

    /** Explicitly invalidates the cache and regenerates the report. */
    @PostMapping("/refresh")
    public Mono<AccessReport> refresh(@PathVariable String org) {
        return accessReportService.getReport(org, true);
    }

    /** Returns just one user's access within the org. */
    @GetMapping("/users/{login}")
    public Mono<Map<String, Object>> getUserAccess(
        @PathVariable String org,
        @PathVariable String login,
        @RequestParam(name = "refresh", required = false, defaultValue = "false") boolean refresh
    ) {
        return accessReportService.getReport(org, refresh)
            .flatMap(report -> {
                UserAccessEntry user = report.users().stream()
                    .filter(u -> u.login().equalsIgnoreCase(login))
                    .findFirst()
                    .orElse(null);

                if (user == null) {
                    return Mono.error(new NotFoundException(
                        "User \"" + login + "\" was not found with access to any repository in \"" + org + "\""
                    ));
                }

                return Mono.just(Map.of(
                    "organization", report.organization(),
                    "generatedAt", report.generatedAt(),
                    "user", user
                ));
            });
    }

    /** Returns just one repository's collaborators within the org. */
    @GetMapping("/repositories/{repo}")
    public Mono<Map<String, Object>> getRepositoryAccess(
        @PathVariable String org,
        @PathVariable String repo,
        @RequestParam(name = "refresh", required = false, defaultValue = "false") boolean refresh
    ) {
        return accessReportService.getReport(org, refresh)
            .flatMap(report -> {
                RepositoryAccessEntry repository = report.repositories().stream()
                    .filter(r -> r.name().equalsIgnoreCase(repo))
                    .findFirst()
                    .orElse(null);

                if (repository == null) {
                    return Mono.error(new NotFoundException(
                        "Repository \"" + repo + "\" was not found in organization \"" + org + "\""
                    ));
                }

                return Mono.just(Map.of(
                    "organization", report.organization(),
                    "generatedAt", report.generatedAt(),
                    "repository", repository
                ));
            });
    }
}
