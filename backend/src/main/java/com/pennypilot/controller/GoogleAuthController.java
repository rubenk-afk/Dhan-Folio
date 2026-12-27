package com.pennypilot.controller;

import com.pennypilot.service.GoogleIdentityService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
public class GoogleAuthController {
    private final GoogleIdentityService google;

    public GoogleAuthController(GoogleIdentityService google) {
        this.google = google;
    }

    record Credential(@NotBlank @Size(max = 8192) String idToken) {}

    @PostMapping("/api/auth/google/challenge")
    public Map<String, String> challenge() {
        return Map.of("nonce", google.challenge(null));
    }

    @PostMapping("/api/auth/google")
    public Map<String, String> signIn(@Valid @RequestBody Credential credential) {
        return google.signIn(google.verify(credential.idToken(), null));
    }

    @PostMapping("/api/profile/google/challenge")
    public Map<String, String> linkChallenge(Authentication auth) {
        return Map.of("nonce", google.challenge((Long) auth.getPrincipal()));
    }

    @PostMapping("/api/profile/google")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void link(@Valid @RequestBody Credential credential, Authentication auth) {
        long userId = (Long) auth.getPrincipal();
        google.link(userId, google.verify(credential.idToken(), userId));
    }
}
