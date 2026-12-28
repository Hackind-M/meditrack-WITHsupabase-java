package com.meditrack;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Scanner;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MediTrackApp {

    public record Session(String accessToken, String userId, String email, String role) {}

    public static class SupabaseClient {
        private final String supabaseUrl;
        private final String anonKey;
        private final HttpClient http;

        public SupabaseClient(String supabaseUrl, String anonKey) {
            this.supabaseUrl = supabaseUrl.replaceAll("/+$", "");
            this.anonKey = anonKey;
            this.http = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(10))
                    .build();
        }

        public Session register(String email, String password, String fullName)
                throws IOException, InterruptedException {
            String body = String.format(
                "{\"email\":\"%s\",\"password\":\"%s\",\"data\":{\"full_name\":\"%s\"}}",
                escapeJson(email), escapeJson(password), escapeJson(fullName)
            );

            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(supabaseUrl + "/auth/v1/signup"))
                    .header("apikey", anonKey)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();

            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            ensureOk(res, "Registration");

            String token = extractJsonString(res.body(), "access_token");
            String userId = extractNestedId(res.body());
            if (token == null || token.isBlank()) {
                return new Session("", userId, email, "patient");
            }
            String role = fetchProfileRole(token, userId);
            return new Session(token, userId, email, role);
        }

        public Session login(String email, String password) throws IOException, InterruptedException {
            String body = String.format(
                "{\"email\":\"%s\",\"password\":\"%s\"}",
                escapeJson(email), escapeJson(password)
            );

            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(supabaseUrl + "/auth/v1/token?grant_type=password"))
                    .header("apikey", anonKey)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();

            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            ensureOk(res, "Login");

            String token = extractJsonString(res.body(), "access_token");
            String userId = extractNestedId(res.body());
            String role = fetchProfileRole(token, userId);
            return new Session(token, userId, email, role);
        }

        private String fetchProfileRole(String token, String userId) throws IOException, InterruptedException {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(supabaseUrl + "/rest/v1/profiles?id=eq." + userId + "&select=role"))
                    .header("apikey", anonKey)
                    .header("Authorization", "Bearer " + token)
                    .GET()
                    .build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() >= 200 && res.statusCode() < 300) {
                String role = extractJsonString(res.body(), "role");
                if (role != null && !role.isBlank()) return role;
            }
            return "patient";
        }

        public void addDoctor(Session s, String fullName, String specialization)
                throws IOException, InterruptedException {
            String body = String.format(
                "{\"user_id\":\"%s\",\"full_name\":\"%s\",\"specialization\":\"%s\"}",
                escapeJson(s.userId()), escapeJson(fullName), escapeJson(specialization)
            );
            postRest(s, "/rest/v1/doctors", body, "Add doctor");
        }

        public String listDoctors(Session s) throws IOException, InterruptedException {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(supabaseUrl + "/rest/v1/doctors?select=id,full_name,specialization"))
                    .header("apikey", anonKey)
                    .header("Authorization", "Bearer " + s.accessToken())
                    .GET()
                    .build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            ensureOk(res, "List doctors");
            return res.body();
        }

        public void addPatient(Session s, String mrn, String fullName, int triageRank)
                throws IOException, InterruptedException {
            String body = String.format(
                "{\"mrn\":\"%s\",\"full_name\":\"%s\",\"triage_rank\":%d}",
                escapeJson(mrn), escapeJson(fullName), triageRank
            );
            postRest(s, "/rest/v1/patients", body, "Add patient");
        }

        public void updatePatientTriage(Session s, String patientId, int triageRank)
                throws IOException, InterruptedException {
            String body = String.format("{\"triage_rank\":%d}", triageRank);
            patchRest(s, "/rest/v1/patients?id=eq." + patientId, body, "Update triage");
        }

        public void deletePatient(Session s, String patientId)
                throws IOException, InterruptedException {
            deleteRest(s, "/rest/v1/patients?id=eq." + patientId, "Delete patient");
        }

        public void updateUserRole(Session s, String targetUserId, String newRole)
                throws IOException, InterruptedException {
            String body = String.format("{\"role\":\"%s\"}", escapeJson(newRole));
            patchRest(s, "/rest/v1/profiles?id=eq." + targetUserId, body, "Update user role");
        }

        public void bookAppointment(Session s, String doctorId, String patientId,
                                    String startsAtIso, String endsAtIso, String reason)
                throws IOException, InterruptedException {
            String body = String.format(
                "{\"doctor_id\":\"%s\",\"patient_id\":\"%s\",\"starts_at\":\"%s\",\"ends_at\":\"%s\",\"reason\":\"%s\"}",
                escapeJson(doctorId), escapeJson(patientId),
                escapeJson(startsAtIso), escapeJson(endsAtIso), escapeJson(reason)
            );
            postRest(s, "/rest/v1/appointments", body, "Book appointment");
        }

        public void updateAppointmentStatus(Session s, String apptId, String status)
                throws IOException, InterruptedException {
            String body = String.format("{\"status\":\"%s\"}", escapeJson(status));
            patchRest(s, "/rest/v1/appointments?id=eq." + apptId, body, "Update appointment status");
        }

        public void addMedicalRecord(Session s, String patientId, String diagnosis, String notes)
                throws IOException, InterruptedException {
            String body = String.format(
                "{\"patient_id\":\"%s\",\"author_id\":\"%s\",\"diagnosis\":\"%s\",\"notes\":\"%s\"}",
                escapeJson(patientId), escapeJson(s.userId()), escapeJson(diagnosis), escapeJson(notes)
            );
            postRest(s, "/rest/v1/medical_records", body, "Save medical record");
        }

        public String listAuditLogs(Session s) throws IOException, InterruptedException {
            requireToken(s);
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(supabaseUrl + "/rest/v1/audit_logs?order=changed_at.desc&limit=50"))
                    .header("apikey", anonKey)
                    .header("Authorization", "Bearer " + s.accessToken())
                    .GET()
                    .build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            ensureOk(res, "List audit logs");
            return res.body();
        }

        private void postRest(Session s, String path, String jsonBody, String action)
                throws IOException, InterruptedException {
            requireToken(s);
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(supabaseUrl + path))
                    .header("apikey", anonKey)
                    .header("Authorization", "Bearer " + s.accessToken())
                    .header("Content-Type", "application/json")
                    .header("Prefer", "return=representation")
                    .POST(HttpRequest.BodyPublishers.ofString(jsonBody))
                    .build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            ensureOk(res, action);
            System.out.println(action + " succeeded: " + res.body());
        }

        private void patchRest(Session s, String path, String jsonBody, String action)
                throws IOException, InterruptedException {
            requireToken(s);
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(supabaseUrl + path))
                    .header("apikey", anonKey)
                    .header("Authorization", "Bearer " + s.accessToken())
                    .header("Content-Type", "application/json")
                    .header("Prefer", "return=representation")
                    .method("PATCH", HttpRequest.BodyPublishers.ofString(jsonBody))
                    .build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            ensureOk(res, action);
            System.out.println(action + " succeeded: " + res.body());
        }

        private void deleteRest(Session s, String path, String action)
                throws IOException, InterruptedException {
            requireToken(s);
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(supabaseUrl + path))
                    .header("apikey", anonKey)
                    .header("Authorization", "Bearer " + s.accessToken())
                    .DELETE()
                    .build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            ensureOk(res, action);
            System.out.println(action + " succeeded.");
        }

        private void requireToken(Session s) {
            if (s.accessToken() == null || s.accessToken().isBlank()) {
                throw new IllegalStateException("No active session token. Confirm email or log in first.");
            }
        }

        private void ensureOk(HttpResponse<String> res, String action) {
            if (res.statusCode() < 200 || res.statusCode() >= 300) {
                throw new RuntimeException(action + " failed (HTTP " + res.statusCode() + "): " + res.body());
            }
        }

        private static String escapeJson(String s) {
            return s.replace("\\", "\\\\").replace("\"", "\\\"");
        }

        private static String extractJsonString(String json, String key) {
            Matcher m = Pattern.compile("\"" + Pattern.quote(key) + "\"\\s*:\\s*\"([^\"]*)\"").matcher(json);
            return m.find() ? m.group(1) : null;
        }

        private static String extractNestedId(String json) {
            Matcher userBlock = Pattern.compile("\"user\"\\s*:\\s*\\{[^}]*\"id\"\\s*:\\s*\"([^\"]+)\"").matcher(json);
            if (userBlock.find()) return userBlock.group(1);
            return extractJsonString(json, "id");
        }
    }

    public static void main(String[] args) {
        String url = System.getenv().getOrDefault("SUPABASE_URL", "");
        String key = System.getenv().getOrDefault("SUPABASE_ANON_KEY", "");
        if (url.isBlank() || key.isBlank()) {
            System.err.println("Set SUPABASE_URL and SUPABASE_ANON_KEY before running.");
            return;
        }

        SupabaseClient client = new SupabaseClient(url, key);
        try (Scanner sc = new Scanner(System.in)) {
            while (true) {
                System.out.println("\n=== MediTrack Java (Supabase) ===");
                System.out.println("1) Register (defaults to patient; Admin promotes roles)");
                System.out.println("2) Login");
                System.out.println("0) Exit");
                System.out.print("> ");
                String choice = sc.nextLine().trim();

                try {
                    switch (choice) {
                        case "1" -> {
                            System.out.print("Email: "); String email = sc.nextLine().trim();
                            System.out.print("Password (min 6): "); String pw = sc.nextLine().trim();
                            System.out.print("Full name: "); String name = sc.nextLine().trim();
                            Session s = client.register(email, pw, name);
                            System.out.println("Registered user ID: " + s.userId());
                            if (!s.accessToken().isBlank()) {
                                RolePages.openLoggedInPage(client, s, sc);
                            } else {
                                System.out.println("Confirm your email, then choose option 2 to log in.");
                            }
                        }
                        case "2" -> {
                            System.out.print("Email: "); String email = sc.nextLine().trim();
                            System.out.print("Password: "); String pw = sc.nextLine().trim();
                            Session s = client.login(email, pw);
                            RolePages.openLoggedInPage(client, s, sc);
                        }
                        case "0" -> { return; }
                        default -> System.out.println("Invalid option.");
                    }
                } catch (Exception e) {
                    System.err.println("Error: " + e.getMessage());
                }
            }
        }
    }
}
