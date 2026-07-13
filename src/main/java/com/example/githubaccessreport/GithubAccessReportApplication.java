package com.example.githubaccessreport;

import com.example.githubaccessreport.config.AppProperties;
import com.example.githubaccessreport.config.GitHubProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication
@EnableConfigurationProperties({GitHubProperties.class, AppProperties.class})
public class GithubAccessReportApplication {

    public static void main(String[] args) {
        SpringApplication.run(GithubAccessReportApplication.class, args);
    }
}
