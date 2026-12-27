package com.pennypilot.service;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;

/** Server-to-server calls only. The phone never supplies an identity or a Supabase token. */
@Component
public class SupabaseAuthClient {
    public record Identity(String issuer, String subject, String email, String name) {}

    private final String issuer;
    private final RestClient client;

    public SupabaseAuthClient(@Value("${app.supabase.auth-url:}") String url,
                              @Value("${app.supabase.publishable-key:}") String key) {
        issuer = url.strip().replaceAll("/+$", "");
        if (issuer.isBlank()) {
            client = null;
            return;
        }
        URI uri = URI.create(issuer);
        boolean local = "127.0.0.1".equals(uri.getHost()) || "localhost".equals(uri.getHost());
        boolean https = "https".equals(uri.getScheme());
        if (issuer.length() > 255 || uri.getHost() == null || uri.getUserInfo() != null
                || uri.getQuery() != null || uri.getFragment() != null
                || !(https || (local && "http".equals(uri.getScheme())))
                || (!local && !key.startsWith("sb_publishable_"))
                || (!key.isBlank() && !key.startsWith("sb_publishable_"))) {
            throw new IllegalArgumentException("Use a trusted HTTPS Auth URL and a Supabase publishable key");
        }
        var transport = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3)).followRedirects(HttpClient.Redirect.NEVER).build());
        transport.setReadTimeout(Duration.ofSeconds(6));
        var builder = RestClient.builder().requestFactory(transport).baseUrl(issuer);
        if (!key.isBlank()) builder.defaultHeader("apikey", key);
        client = builder.build();
    }

    public void signup(String email, String password, String name) {
        var response = post("/signup", Map.of("email", email, "password", password,
                "data", Map.of("name", name)), false);
        if (response == null) throw unavailable();
        if (response.hasNonNull("access_token")) {
            // Auto-confirm is incompatible with the registration lesson.
            closeSession(response.path("access_token").stringValue(""));
            throw unavailable();
        }
    }

    public void resend(String email) {
        post("/resend", Map.of("email", email, "type", "signup"), false);
    }

    public void sendCode(String email, boolean createUser) {
        post("/otp", Map.of("email", email, "create_user", createUser), false);
    }

    public Identity verify(String email, String code) {
        return verifiedUser(email, post("/verify", Map.of("type", "email", "email", email, "token", code), true));
    }

    public Identity password(String email, String password) {
        return verifiedUser(email, post("/token?grant_type=password",
                Map.of("email", email, "password", password), true));
    }

    private JsonNode post(String path, Map<String, ?> body, boolean checking) {
        if (client == null) throw unavailable();
        try {
            return client.post().uri(path).contentType(MediaType.APPLICATION_JSON)
                    .body(body).retrieve().body(JsonNode.class);
        } catch (RestClientResponseException ex) {
            int status = ex.getStatusCode().value();
            if (status == 429) throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
            if (status == 400 || status == 403 || status == 422) {
                if (checking) throw invalid();
                if ("/recover".equals(path) || "/otp".equals(path) || "/resend".equals(path)) return null;
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            }
            throw unavailable();
        } catch (RestClientException ex) {
            throw unavailable();
        }
    }

    public void recover(String email) {
        post("/recover", Map.of("email", email), false);
    }

    public Identity reset(String email, String code, String password) {
        return verifiedUser(email, post("/verify", Map.of("type","recovery","email",email,"token",code), true), password);
    }

    private Identity verifiedUser(String email, JsonNode session) {
        return verifiedUser(email, session, null);
    }

    private Identity verifiedUser(String email, JsonNode session, String newPassword) {
        String token = session == null ? "" : session.path("access_token").stringValue("");
        if (token.isBlank()) throw invalid();
        try {
            JsonNode user = client.get().uri("/user").headers(h -> h.setBearerAuth(token))
                    .retrieve().body(JsonNode.class);
            if (user == null || !email.equalsIgnoreCase(user.path("email").stringValue(""))
                    || user.path("email_confirmed_at").stringValue("").isBlank()
                    || !"authenticated".equals(user.path("aud").stringValue(""))
                    || user.path("is_anonymous").asBoolean(false)) throw invalid();
            String id = user.path("id").stringValue("");
            if (!UUID.fromString(id).toString().equals(id)) throw invalid();
            String name = user.path("user_metadata").path("name").stringValue("").strip();
            if (name.isBlank() || name.length() > 100) name = email.split("@", 2)[0];
            if (newPassword != null) {
                client.put().uri("/user").headers(h -> h.setBearerAuth(token))
                        .contentType(MediaType.APPLICATION_JSON).body(Map.of("password",newPassword))
                        .retrieve().toBodilessEntity();
            }
            return new Identity(issuer, id, email, name);
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().value() == 422) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            throw unavailable();
        } catch (IllegalArgumentException invalidId) {
            throw invalid();
        } catch (RestClientException ex) {
            throw unavailable();
        } finally {
            // PennyPilot owns the new session. No provider refresh token is kept.
            closeSession(token);
        }
    }

    private void closeSession(String token) {
        try {
            client.post().uri("/logout?scope=local").headers(h -> h.setBearerAuth(token))
                    .retrieve().toBodilessEntity();
        } catch (RestClientException ex) {
            throw unavailable();
        }
    }

    private static ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED);
    }

    private static ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
    }
}
