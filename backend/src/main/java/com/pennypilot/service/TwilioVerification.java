package com.pennypilot.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Map;

@Service
public class TwilioVerification {
    public static final String SID_PATTERN = "VE[0-9a-fA-F]{32}";
    private final RestClient client;
    private final JsonMapper json;

    @Autowired
    public TwilioVerification(
            @Value("${TWILIO_VERIFY_SERVICE_SID:}") String serviceSid,
            @Value("${TWILIO_VERIFY_API_KEY_SID:}") String apiKeySid,
            @Value("${TWILIO_VERIFY_API_KEY_SECRET:}") String apiKeySecret,
            JsonMapper json) {
        this(serviceSid, apiKeySid, apiKeySecret, json, RestClient.builder().requestFactory(requestFactory()));
    }

    TwilioVerification(String serviceSid, String apiKeySid, String apiKeySecret, JsonMapper json,
                       RestClient.Builder builder) {
        this.json = json;
        boolean configured = serviceSid.matches("VA[0-9a-fA-F]{32}")
                && apiKeySid.matches("SK[0-9a-fA-F]{32}") && !apiKeySecret.isBlank();
        client = configured ? builder
                .baseUrl("https://verify.twilio.com/v2/Services/" + serviceSid)
                .defaultHeaders(headers -> headers.setBasicAuth(apiKeySid, apiKeySecret))
                .build() : null;
    }

    private static JdkClientHttpRequestFactory requestFactory() {
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3)).build());
        factory.setReadTimeout(Duration.ofSeconds(6));
        return factory;
    }

    public String start(String channel, String destination, String sourceAddress) {
        JsonNode result = post("/Verifications", Map.of(
                "Channel", channel, "To", destination,
                "RateLimits", json.writeValueAsString(Map.of("end_user_ip_address", sourceAddress))
        ), false);
        String sid = result.path("sid").stringValue("");
        if (!sid.matches(SID_PATTERN) || !"pending".equals(result.path("status").stringValue(""))) {
            throw unavailable();
        }
        return sid;
    }

    public void check(String channel, String destination, String verificationId, String code) {
        JsonNode result = post("/VerificationCheck", Map.of("VerificationSid", verificationId, "Code", code), true);
        if (!"approved".equals(result.path("status").stringValue(""))
                || !verificationId.equals(result.path("sid").stringValue(""))
                || !channel.equals(result.path("channel").stringValue(""))
                || !destination.equals(result.path("to").stringValue(""))) {
            throw invalidCode();
        }
    }

    private JsonNode post(String path, Map<String, String> fields, boolean checking) {
        if (client == null) throw unavailable();

        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        fields.forEach(form::add);
        try {
            JsonNode result = client.post().uri(path)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(form)
                    .retrieve().body(JsonNode.class);
            if (result == null) throw unavailable();
            return result;
        } catch (RestClientResponseException failure) {
            int status = failure.getStatusCode().value();
            if (status == 429) {
                throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Wait before requesting another code");
            }
            if (checking && (status == 400 || status == 404)) throw invalidCode();
            throw unavailable();
        } catch (RestClientException failure) {
            throw unavailable();
        }
    }

    private static ResponseStatusException invalidCode() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Verification code is invalid or expired");
    }

    private static ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Verification delivery is unavailable");
    }
}
