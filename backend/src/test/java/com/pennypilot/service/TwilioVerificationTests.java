package com.pennypilot.service;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class TwilioVerificationTests {
    private static final String SERVICE_ID = "VA" + "a".repeat(32);
    private static final String VERIFICATION_ID = "VE" + "d".repeat(32);
    private static final String BASE_URL = "https://verify.twilio.com/v2/Services/" + SERVICE_ID;
    private static final String DESTINATION = "tester@example.invalid";
    private static final String CODE = "816392";
    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final JsonMapper json = JsonMapper.builder().build();
    private final TwilioVerification provider =
            new TwilioVerification(SERVICE_ID, "SK" + "c".repeat(32), "test-only", json, builder);

    @Test
    void sendsThroughCorrectChannelAndChecksByVerificationId() {
        server.expect(requestTo(BASE_URL + "/Verifications")).andExpect(method(HttpMethod.POST))
                .andExpect(content().formDataContains(Map.of("To", DESTINATION, "Channel", "email",
                        "RateLimits", "{\"end_user_ip_address\":\"127.0.0.1\"}")))
                .andRespond(withSuccess(json.writeValueAsString(Map.of("sid", VERIFICATION_ID, "status", "pending")),
                        MediaType.APPLICATION_JSON));
        expectCheck("email", DESTINATION, "approved");
        assertEquals(VERIFICATION_ID, provider.start("email", DESTINATION, "127.0.0.1"));
        provider.check("email", DESTINATION, VERIFICATION_ID, CODE);
        server.verify();
    }

    @Test
    void rejectsApprovalForAnotherDestinationAndExpiredCode() {
        expectCheck("email", "someone-else@example.invalid", "approved");
        server.expect(requestTo(BASE_URL + "/VerificationCheck")).andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertEquals(HttpStatus.UNAUTHORIZED, assertThrows(ResponseStatusException.class,
                () -> provider.check("email", DESTINATION, VERIFICATION_ID, CODE)).getStatusCode());
        assertEquals(HttpStatus.UNAUTHORIZED, assertThrows(ResponseStatusException.class,
                () -> provider.check("email", DESTINATION, VERIFICATION_ID, CODE)).getStatusCode());
        server.verify();
    }

    @Test
    void failsClosedWithoutDeliveryCredentials() {
        var unconfigured = new TwilioVerification("", "", "", json, builder);
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, assertThrows(ResponseStatusException.class,
                () -> unconfigured.start("email", DESTINATION, "127.0.0.1")).getStatusCode());
        server.verify();
    }

    private void expectCheck(String channel, String destination, String status) {
        server.expect(requestTo(BASE_URL + "/VerificationCheck")).andExpect(method(HttpMethod.POST))
                .andExpect(content().formDataContains(Map.of("VerificationSid", VERIFICATION_ID, "Code", CODE)))
                .andRespond(withSuccess(json.writeValueAsString(Map.of(
                        "sid", VERIFICATION_ID, "channel", channel, "to", destination, "status", status)),
                        MediaType.APPLICATION_JSON));
    }
}
