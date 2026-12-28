
package com.pennypilot.controller;

import com.pennypilot.dto.LoginRequest;
import com.pennypilot.security.JwtService;
import com.pennypilot.security.AuthSessions;
import com.pennypilot.security.LoginMfa;
import org.springframework.transaction.annotation.Transactional;
import com.pennypilot.service.UserService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final UserService userService;
    private final JwtService jwtService;
    private final AuthSessions sessions;
    private final LoginMfa mfa;

    public AuthController(
            UserService userService,
            JwtService jwtService, AuthSessions sessions,LoginMfa mfa) {

        this.userService = userService;
        this.jwtService = jwtService;
        this.sessions = sessions;
        this.mfa=mfa;
    }

    @Transactional
    @PostMapping("/login")
    public ResponseEntity<Map<String, String>> login(
            @Valid @RequestBody LoginRequest request) {

        Long userId = userService.verifyLogin(request);

        var challenge=mfa.begin(userId,"legacy");
        if(challenge!=null)return ResponseEntity.ok(challenge);

        String token = jwtService.generateToken(userId);

        return ResponseEntity.ok(
                Map.of(
                        "accessToken", token,
                        "tokenType", "Bearer"
                )
        );
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(Authentication auth) {
        sessions.close((Long) auth.getPrincipal(), (UUID) auth.getDetails());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/me")
    public ResponseEntity<Map<String, Long>> me(
            Authentication authentication) {

        Long userId = (Long) authentication.getPrincipal();

        return ResponseEntity.ok(
                Map.of("id", userId)
        );
    }
}
