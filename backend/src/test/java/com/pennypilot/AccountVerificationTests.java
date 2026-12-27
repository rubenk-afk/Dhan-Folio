package com.pennypilot;

import com.pennypilot.repository.UserRepository;
import com.pennypilot.service.TwilioVerification;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AccountVerificationTests extends MySqlIntegrationTest {
    private static final String EMAIL_ID = "VE" + "a".repeat(32);
    private static final String PHONE_ID = "VE" + "b".repeat(32);
    private static final String WRONG_CODE = "904256";
    private static final String CODE = "816392";

    @Value("${local.server.port}") int port;
    @Autowired UserRepository users;
    @Autowired JsonMapper json;
    @MockitoBean TwilioVerification provider;

    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    @Test
    void emailSignupNeedsAnApprovedCodeAndExistingPasswordLoginWorks() throws Exception {
        String email = UUID.randomUUID() + "@example.invalid";
        var account = Map.of("name", "Email tester", "email", email, "password", "Test-password-1");
        when(provider.start("email", email, "127.0.0.1")).thenReturn(EMAIL_ID);
        doThrow(invalidCode()).when(provider).check("email", email, EMAIL_ID, WRONG_CODE);
        doNothing().doThrow(invalidCode()).when(provider).check("email", email, EMAIL_ID, CODE);

        assertEquals(404, post("/api/users", account).statusCode());
        var started = post("/api/auth/verification/start", Map.of("channel", "email", "destination", email));
        assertEquals(200, started.statusCode());
        assertEquals(EMAIL_ID, json.readTree(started.body()).path("verificationId").asText());
        assertEquals(401, post("/api/auth/verification/email-registration",
                Map.of("account", account, "proof", proof(EMAIL_ID, WRONG_CODE))).statusCode());
        assertTrue(users.findByEmailIgnoreCase(email).isEmpty());

        var request = Map.of("account", account, "proof", proof(EMAIL_ID, CODE));
        var registered = post("/api/auth/verification/email-registration", request);
        assertEquals(200, registered.statusCode());
        var user = users.findByEmailIgnoreCase(email).orElseThrow();
        assertSession(registered, user.getId());
        assertEquals(401, post("/api/auth/verification/email-registration", request).statusCode());
        assertSession(post("/api/auth/login", Map.of("email", email, "password", "Test-password-1")), user.getId());
    }

    @Test
    void phoneSignupAndSubsequentSmsSignInUseTheSameAccount() throws Exception {
        String phone = "+919876543210";
        String loginId = "VE" + "c".repeat(32);
        when(provider.start("sms", phone, "127.0.0.1")).thenReturn(PHONE_ID, loginId);
        assertEquals(400, post("/api/auth/verification/start",
                Map.of("channel", "sms", "destination", "9876543210")).statusCode());

        var started = post("/api/auth/verification/start", Map.of("channel", "sms", "destination", phone));
        assertEquals(200, started.statusCode());
        assertEquals(PHONE_ID, json.readTree(started.body()).path("verificationId").asText());
        assertTrue(users.findByVerifiedPhone(phone).isEmpty());

        var registered = post("/api/auth/verification/phone-registration",
                Map.of("name", "Phone tester", "phone", phone, "proof", proof(PHONE_ID, CODE)));
        assertEquals(200, registered.statusCode());
        var user = users.findByVerifiedPhone(phone).orElseThrow();
        assertNull(user.getEmail());
        assertNull(user.getPasswordHash());
        assertSession(registered, user.getId());

        var signInStarted = post("/api/auth/verification/start", Map.of("channel", "sms", "destination", phone));
        assertEquals(200, signInStarted.statusCode());
        assertEquals(loginId, json.readTree(signInStarted.body()).path("verificationId").asText());
        var signedIn = post("/api/auth/verification/phone-login", Map.of("phone", phone, "proof", proof(loginId, CODE)));
        assertSession(signedIn, user.getId());
        verify(provider).check("sms", phone, PHONE_ID, CODE);
        verify(provider).check("sms", phone, loginId, CODE);
    }

    @Test
    void verificationOutageAndMissingProofCannotCreateAnAccount() throws Exception {
        String email = UUID.randomUUID() + "@example.invalid";
        when(provider.start("email", email, "127.0.0.1"))
                .thenThrow(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE));
        assertEquals(503, post("/api/auth/verification/start",
                Map.of("channel", "email", "destination", email)).statusCode());
        assertEquals(400, post("/api/auth/verification/email-registration",
                Map.of("account", Map.of("name", "Tester", "email", email, "password", "Test-password-1"))).statusCode());
        assertTrue(users.findByEmailIgnoreCase(email).isEmpty());
        verify(provider, never()).check(anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void emailRecoveryRequiresApprovedProofAndEndsOldSessions() throws Exception {
        String email = UUID.randomUUID() + "@example.invalid";
        var registration = post("/api/auth/verification/email-registration", Map.of("account",
                Map.of("name", "Recovery test", "email", email, "password", "Test-password-1"), "proof", proof(EMAIL_ID, CODE)));
        assertEquals(200, registration.statusCode());
        String oldToken = json.readTree(registration.body()).path("accessToken").asText();
        String recoveryId = "VE" + "d".repeat(32);
        doThrow(invalidCode()).when(provider).check("email", email, recoveryId, WRONG_CODE);
        assertEquals(401, post("/api/auth/verification/email-recovery", Map.of("email", email,
                "newPassword", "Replacement-password-1", "proof", proof(recoveryId, WRONG_CODE))).statusCode());
        assertEquals(200, post("/api/auth/verification/email-recovery", Map.of("email", email,
                "newPassword", "Replacement-password-1", "proof", proof(recoveryId, CODE))).statusCode());
        var me = request("/api/auth/me").header("Authorization", "Bearer " + oldToken).GET().build();
        assertEquals(401, client.send(me, HttpResponse.BodyHandlers.ofString()).statusCode());
        assertEquals(401, post("/api/auth/login", Map.of("email", email, "password", "Test-password-1")).statusCode());
        assertEquals(200, post("/api/auth/login", Map.of("email", email, "password", "Replacement-password-1")).statusCode());
    }

    @Test
    void emailChangeRequiresPasswordAndVerificationAndEndsSessions() throws Exception {
        String oldEmail = UUID.randomUUID() + "@example.invalid";
        String newEmail = UUID.randomUUID() + "@example.invalid";
        var registered = post("/api/auth/verification/email-registration", Map.of("account",
                Map.of("name", "Email change", "email", oldEmail, "password", "Test-password-1"), "proof", proof(EMAIL_ID, CODE)));
        String token = json.readTree(registered.body()).path("accessToken").asText();
        var values = Map.of("email", newEmail, "verificationId", EMAIL_ID, "code", CODE, "currentPassword", "Test-password-1");
        var request = request("/api/profile/email").header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(values))).build();
        assertEquals(204, client.send(request, HttpResponse.BodyHandlers.ofString()).statusCode());
        verify(provider).check("email", newEmail, EMAIL_ID, CODE);
        assertTrue(users.findByEmailIgnoreCase(newEmail).isPresent());
        var me = request("/api/auth/me").header("Authorization", "Bearer " + token).GET().build();
        assertEquals(401, client.send(me, HttpResponse.BodyHandlers.ofString()).statusCode());
        assertEquals(200, post("/api/auth/login", Map.of("email", newEmail, "password", "Test-password-1")).statusCode());
    }

    @Test
    void changingPhoneVerifiesBothNumbersAndRevokesSessions() throws Exception {
        String current = "+919876543211", replacement = "+919876543212";
        String newId = "VE" + "e".repeat(32);
        var registered = post("/api/auth/verification/phone-registration", Map.of(
                "name", "Phone change", "phone", current, "proof", proof(PHONE_ID, CODE)));
        assertEquals(200, registered.statusCode());
        String token = json.readTree(registered.body()).path("accessToken").asText();
        var payload = Map.of("phone", replacement, "oldVerificationId", PHONE_ID, "oldCode", CODE,
                "newVerificationId", newId, "newCode", CODE);
        var req = request("/api/profile/phone").header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(payload))).build();
        assertEquals(204, client.send(req, HttpResponse.BodyHandlers.ofString()).statusCode());
        verify(provider, times(2)).check("sms", current, PHONE_ID, CODE);
        verify(provider).check("sms", replacement, newId, CODE);
        assertTrue(users.findByVerifiedPhone(current).isEmpty());
        assertTrue(users.findByVerifiedPhone(replacement).isPresent());
        var me = request("/api/auth/me").header("Authorization", "Bearer " + token).GET().build();
        assertEquals(401, client.send(me, HttpResponse.BodyHandlers.ofString()).statusCode());
    }

    private void assertSession(HttpResponse<String> response, long expectedId) throws Exception {
        assertEquals(200, response.statusCode());
        String token = json.readTree(response.body()).path("accessToken").asText();
        var request = request("/api/auth/me").header("Authorization", "Bearer " + token).GET().build();
        var me = client.send(request, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, me.statusCode());
        assertEquals(expectedId, json.readTree(me.body()).path("id").asLong());
    }

    private HttpResponse<String> post(String path, Map<String, ?> body) throws Exception {
        var request = request(path).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(10));
    }

    private static Map<String, String> proof(String id, String code) {
        return Map.of("verificationId", id, "code", code);
    }

    private static ResponseStatusException invalidCode() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED);
    }
}
