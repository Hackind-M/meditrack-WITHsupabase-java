package com.meditrack.security;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class RoleResolver {
    private static final Pattern ROLE_PATTERN = Pattern.compile("\"role\"\\s*:\\s*\"([^\"]+)\"");
    private static final Set<String> KNOWN_ROLES =
            Set.of("ADMIN", "RECEPTIONIST", "NURSE", "DOCTOR", "PATIENT");

    private final HttpClient http;
    private final String supabaseUrl;
    private final String anonKey;

    public RoleResolver(String supabaseUrl, String anonKey) {
        this.http = HttpClient.newHttpClient();
        this.supabaseUrl = supabaseUrl.replaceAll("/+$", "");
        this.anonKey = anonKey;
    }

    public String resolveRole(String accessToken, String userId) {
        if (accessToken == null || accessToken.isBlank() || userId == null || userId.isBlank()) {
            throw new RoleResolutionException("Missing accessToken or userId for profile role lookup");
        }

        String endpoint = supabaseUrl + "/rest/v1/profiles?id=eq." + userId + "&select=role";
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(endpoint))
                .header("apikey", anonKey)
                .header("Authorization", "Bearer " + accessToken)
                .header("Accept", "application/json")
                .GET()
                .build();

        HttpResponse<String> res;
        try {
            res = http.send(req, HttpResponse.BodyHandlers.ofString());
        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            throw new RoleResolutionException("Profile role request failed: " + e.getMessage(), e);
        }

        int status = res.statusCode();
        if (status < 200 || status >= 300) {
            throw new RoleResolutionException(
                    "Profile role lookup rejected (HTTP " + status + "): " + res.body());
        }

        Matcher m = ROLE_PATTERN.matcher(res.body());
        if (!m.find()) {
            throw new RoleResolutionException(
                    "Profile role missing in response body: " + res.body());
        }

        String normalized = m.group(1).trim().toUpperCase(Locale.ROOT);
        if (!KNOWN_ROLES.contains(normalized)) {
            throw new RoleResolutionException("Unknown role value: " + normalized);
        }
        return normalized;
    }

    public static class RoleResolutionException extends RuntimeException {
        public RoleResolutionException(String message) {
            super(message);
        }
        public RoleResolutionException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
