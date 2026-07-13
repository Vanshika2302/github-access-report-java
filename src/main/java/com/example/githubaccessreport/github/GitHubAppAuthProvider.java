package com.example.githubaccessreport.github;

import com.fasterxml.jackson.databind.JsonNode;
import com.example.githubaccessreport.config.GitHubProperties;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Instant;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Auth provider backed by a GitHub App installation. Signs a short-lived JWT
 * with the App's private key, exchanges it for an installation access
 * token, and caches that token in memory until shortly before it expires.
 */
public class GitHubAppAuthProvider implements GitHubAuthProvider {

    private static final Base64.Encoder BASE64_URL_NO_PAD = Base64.getUrlEncoder().withoutPadding();

    private final String appId;
    private final String installationId;
    private final PrivateKey privateKey;
    private final WebClient tokenExchangeClient;

    private final AtomicReference<Mono<CachedToken>> cachedToken = new AtomicReference<>();

    public GitHubAppAuthProvider(GitHubProperties properties, WebClient.Builder webClientBuilder) {
        this.appId = properties.getApp().getId();
        this.installationId = properties.getApp().getInstallationId();
        this.privateKey = loadPrivateKey(properties);
        // Deliberately a separate, unauthenticated WebClient: this is the client used
        // to *obtain* the credential the main authenticated client will use, so it
        // can't depend on that client's auth filter without a circular dependency.
        this.tokenExchangeClient = webClientBuilder
            .baseUrl("https://api.github.com")
            .defaultHeader("Accept", "application/vnd.github+json")
            .defaultHeader("X-GitHub-Api-Version", "2022-11-28")
            .build();
    }

    @Override
    public Mono<String> getToken() {
        Mono<CachedToken> current = cachedToken.get();
        if (current == null) {
            return refreshAndCache();
        }
        return current.flatMap(token -> {
            if (token.expiresAt().isAfter(Instant.now().plusSeconds(60))) {
                return Mono.just(token.value());
            }
            return refreshAndCache();
        });
    }

    private Mono<String> refreshAndCache() {
        Mono<CachedToken> fresh = fetchInstallationToken().cache();
        cachedToken.set(fresh);
        return fresh.map(CachedToken::value);
    }

    private Mono<CachedToken> fetchInstallationToken() {
        String jwt = signAppJwt();
        return tokenExchangeClient.post()
            .uri("/app/installations/{installationId}/access_tokens", installationId)
            .header("Authorization", "Bearer " + jwt)
            .retrieve()
            .bodyToMono(JsonNode.class)
            .map(json -> new CachedToken(
                json.get("token").asText(),
                Instant.parse(json.get("expires_at").asText())
            ));
    }

    private String signAppJwt() {
        try {
            Instant now = Instant.now();
            String header = base64UrlEncode("{\"alg\":\"RS256\",\"typ\":\"JWT\"}");
            String payload = base64UrlEncode(String.format(
                "{\"iat\":%d,\"exp\":%d,\"iss\":\"%s\"}",
                now.minusSeconds(60).getEpochSecond(),
                now.plusSeconds(540).getEpochSecond(), // GitHub caps this at 10 minutes
                appId
            ));
            String signingInput = header + "." + payload;

            Signature signature = Signature.getInstance("SHA256withRSA");
            signature.initSign(privateKey);
            signature.update(signingInput.getBytes(StandardCharsets.UTF_8));
            String encodedSignature = BASE64_URL_NO_PAD.encodeToString(signature.sign());

            return signingInput + "." + encodedSignature;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to sign GitHub App JWT", e);
        }
    }

    private static String base64UrlEncode(String value) {
        return BASE64_URL_NO_PAD.encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    private static PrivateKey loadPrivateKey(GitHubProperties properties) {
        try {
            String pem = properties.getApp().getPrivateKey();
            if (pem == null || pem.isBlank()) {
                String path = properties.getApp().getPrivateKeyPath();
                if (path == null || path.isBlank()) {
                    throw new IllegalStateException(
                        "GitHub App auth requires github.app.private-key or github.app.private-key-path"
                    );
                }
                pem = Files.readString(Path.of(path));
            }

            String normalized = pem
                .replace("-----BEGIN PRIVATE KEY-----", "")
                .replace("-----END PRIVATE KEY-----", "")
                .replaceAll("\\s", "");

            if (pem.contains("BEGIN RSA PRIVATE KEY")) {
                throw new IllegalStateException(
                    "The configured private key is in PKCS#1 format (\"BEGIN RSA PRIVATE KEY\"). "
                        + "Convert it to PKCS#8 first: "
                        + "openssl pkcs8 -topk8 -inform PEM -outform PEM -in original.pem -out private-key.pem -nocrypt"
                );
            }

            byte[] decoded = Base64.getDecoder().decode(normalized);
            PKCS8EncodedKeySpec keySpec = new PKCS8EncodedKeySpec(decoded);
            KeyFactory keyFactory = KeyFactory.getInstance("RSA");
            return keyFactory.generatePrivate(keySpec);
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to load GitHub App private key", e);
        }
    }

    private record CachedToken(String value, Instant expiresAt) {
    }
}
