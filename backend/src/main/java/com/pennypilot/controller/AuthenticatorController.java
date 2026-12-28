package com.pennypilot.controller;

import com.pennypilot.security.AuthenticatorService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/security")
public class AuthenticatorController {
    private final AuthenticatorService service;
    public AuthenticatorController(AuthenticatorService service) { this.service=service; }
    record Proof(@NotBlank String code) {}
    record Password(@NotBlank String password) {}
    record Verified(boolean verified, boolean authenticatorRequired) {}
    record Recovery(List<String> recoveryCodes) {}
    private static long user(Authentication auth) { return (Long)auth.getPrincipal(); }
    private static UUID session(Authentication auth) { return (UUID)auth.getDetails(); }
    @GetMapping("/totp")
    public AuthenticatorService.Status status(Authentication auth) { return service.status(user(auth)); }
    @GetMapping("/events")
    public List<AuthenticatorService.Event> events(Authentication auth) { return service.events(user(auth)); }
    @PostMapping("/reauth")
    public Verified reauth(Authentication auth,@Valid @RequestBody Password input) {
        if(!service.reauthenticate(user(auth),session(auth),input.password()))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Password verification failed or temporarily blocked");
        return new Verified(true,service.status(user(auth)).enabled());
    }
    @PostMapping("/totp/start")
    public AuthenticatorService.Start start(Authentication auth) { return service.start(user(auth),session(auth)); }
    @PostMapping("/totp/confirm")
    public Recovery confirm(Authentication auth,@Valid @RequestBody Proof input) {
        var codes=service.confirm(user(auth),session(auth),input.code());
        if(codes==null)throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Invalid code or temporarily blocked");
        return new Recovery(codes);
    }
    @PostMapping("/totp/verify")
    public Verified verify(Authentication auth,@Valid @RequestBody Proof input) {
        if(!service.verify(user(auth),session(auth),input.code()))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Invalid code or temporarily blocked");
        return new Verified(true,false);
    }
    @DeleteMapping("/totp")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void disable(Authentication auth) { service.disable(user(auth),session(auth)); }
}
