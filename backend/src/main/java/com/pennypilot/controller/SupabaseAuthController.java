package com.pennypilot.controller;

import com.pennypilot.service.SupabaseAuthClient;
import com.pennypilot.service.SupabaseIdentityService;
import com.pennypilot.service.UserService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Map;
import com.pennypilot.security.AuthSessions;
import com.pennypilot.security.LoginMfa;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
public class SupabaseAuthController {
    private final SupabaseAuthClient auth;
    private final SupabaseIdentityService identities;

    private final SessionController devices;
    private final AuthSessions sessions;
    private final LoginMfa mfa;

    public SupabaseAuthController(SupabaseAuthClient auth, SupabaseIdentityService identities,
                                  SessionController devices, AuthSessions sessions,LoginMfa mfa) {
        this.devices = devices;
        this.sessions = sessions;
        this.auth = auth;
        this.mfa=mfa;
        this.identities = identities;
    }

    record Registration(@NotBlank @Size(max=100) String name,
                        @NotBlank @Email @Size(max=254) String email,
                        @NotBlank @Size(min=8, max=72) String password) {}
    record EmailOnly(@NotBlank @Email @Size(max=254) String email) {}
    record Password(@NotBlank @Email @Size(max=254) String email,
                    @NotBlank @Size(max=72) String password) {}
    record Proof(@NotBlank @Email @Size(max=254) String email,
                 @NotBlank @Pattern(regexp="[0-9]{6}") String code) {}
    record LinkProof(@NotBlank @Pattern(regexp="[0-9]{6}") String code) {}

    @PostMapping("/api/auth/supabase/signup")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void signup(@Valid @RequestBody Registration input) {
        UserService.validateRegistrationPassword(input.password());
        auth.signup(UserService.normalizeEmail(input.email()), input.password(), input.name().strip());
    }

    @PostMapping("/api/auth/supabase/resend")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resend(@Valid @RequestBody EmailOnly input) {
        auth.resend(UserService.normalizeEmail(input.email()));
    }

    @PostMapping("/api/auth/supabase/otp")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void otp(@Valid @RequestBody EmailOnly input) {
        auth.sendCode(UserService.normalizeEmail(input.email()), false);
    }

    @PostMapping("/api/auth/supabase/verify")
    public Map<String, String> verify(@Valid @RequestBody Proof input,
            @RequestHeader(value="X-Folio-Client",required=false) String client, HttpServletResponse response) {
        if (devices.enabled) devices.check(client);
        var identity = auth.verify(UserService.normalizeEmail(input.email()), input.code());
        if (!devices.enabled) return identities.signIn(identity, true);
        long user=identities.resolve(identity, true);
        var challenge=mfa.begin(user,client);
        return challenge==null?devices.issue(user, client, response):challenge;
    }

    @PostMapping("/api/auth/supabase/login")
    public Map<String, String> login(@Valid @RequestBody Password input) {
        String email = UserService.normalizeEmail(input.email());
        var identity = auth.password(email, input.password());
        if (!devices.enabled) return identities.signIn(identity, false);
        identities.resolve(identity, false);
        auth.sendCode(email, false);
        return Map.of("requiresCode", "true");
    }

    record Reset(@NotBlank @Email @Size(max=254) String email,
                 @NotBlank @Pattern(regexp="[0-9]{6}") String code,
                 @NotBlank @Size(min=8, max=72) String password) {}

    @PostMapping("/api/auth/supabase/recover")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void recover(@Valid @RequestBody EmailOnly input) {
        auth.recover(UserService.normalizeEmail(input.email()));
    }

    @PostMapping("/api/auth/supabase/reset")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reset(@Valid @RequestBody Reset input) {
        UserService.validateRegistrationPassword(input.password());
        var identity = auth.reset(UserService.normalizeEmail(input.email()), input.code(), input.password());
        sessions.closeAll(identities.resolve(identity, false));
    }

    @PostMapping("/api/profile/supabase/start")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void startLink(Authentication session) {
        auth.sendCode(identities.emailForLink((Long) session.getPrincipal()), true);
    }

    @PostMapping("/api/profile/supabase/link")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void link(Authentication session, @Valid @RequestBody LinkProof input) {
        long user = (Long) session.getPrincipal();
        String email = identities.emailForLink(user);
        identities.link(user, auth.verify(email, input.code()));
    }
}
