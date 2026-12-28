package com.pennypilot.controller;

import com.pennypilot.dto.RegisterRequest;
import com.pennypilot.security.JwtService;
import com.pennypilot.security.LoginMfa;
import com.pennypilot.service.TwilioVerification;
import com.pennypilot.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

@RestController
@RequestMapping("/api/auth/verification")
public class VerificationController {
    private static final String PHONE_PATTERN = "\\+[1-9][0-9]{7,14}";

    private final TwilioVerification verification;
    private final UserService users;
    private final JwtService jwt;
    private final LoginMfa mfa;

    public VerificationController(TwilioVerification verification, UserService users, JwtService jwt,LoginMfa mfa) {
        this.verification = verification;
        this.users = users;
        this.jwt = jwt;
        this.mfa=mfa;
    }

    @PostMapping("/start")
    public Map<String, String> start(@Valid @RequestBody Start request, HttpServletRequest http) {
        String destination;
        if ("email".equals(request.channel())) {
            if (!request.destination().matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter a valid email address");
            }
            destination = UserService.normalizeEmail(request.destination());
        } else {
            if (!request.destination().matches(PHONE_PATTERN)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Include the country code");
            }
            destination = request.destination();
        }
        return Map.of("verificationId", verification.start(request.channel(), destination, http.getRemoteAddr()));
    }

    @PostMapping("/email-registration")
    public Map<String, String> registerEmail(@Valid @RequestBody EmailRegistration request) {
        RegisterRequest account = request.account();
        UserService.validateRegistrationPassword(account.getPassword());
        check("email", UserService.normalizeEmail(account.getEmail()), request.proof());
        return session(users.registerUser(account));
    }

    @PostMapping("/phone-registration")
    public Map<String, String> registerPhone(@Valid @RequestBody PhoneRegistration request) {
        check("sms", request.phone(), request.proof());
        return session(users.registerVerifiedPhone(request.name(), request.phone()));
    }

    @PostMapping("/phone-login")
    public Map<String, String> signInByPhone(@Valid @RequestBody PhoneLogin request) {
        check("sms", request.phone(), request.proof());
        return session(users.findVerifiedPhoneAccount(request.phone()));
    }

    @PostMapping("/email-recovery")
    public Map<String, Boolean> recoverEmail(@Valid @RequestBody EmailRecovery request) {
        UserService.validateRegistrationPassword(request.newPassword());
        String email = UserService.normalizeEmail(request.email());
        check("email", email, request.proof());
        users.resetVerifiedEmailPassword(email, request.newPassword());
        return Map.of("updated", true);
    }

    private void check(String channel, String destination, Proof proof) {
        verification.check(channel, destination, proof.verificationId(), proof.code());
    }

    private Map<String, String> session(Long userId) {
        var challenge=mfa.begin(userId,"legacy");
        return challenge==null?Map.of("accessToken", jwt.generateToken(userId), "tokenType", "Bearer"):challenge;
    }

    record Start(
            @NotNull @Pattern(regexp = "email|sms") String channel,
            @NotBlank @Size(max = 254) String destination
    ) {}

    record Proof(
            @NotNull @Pattern(regexp = TwilioVerification.SID_PATTERN) String verificationId,
            @NotNull @Pattern(regexp = "[0-9]{6}") String code
    ) {}

    record EmailRegistration(@NotNull @Valid RegisterRequest account, @NotNull @Valid Proof proof) {}

    record PhoneRegistration(
            @NotBlank @Size(max = 255) String name,
            @NotNull @Pattern(regexp = PHONE_PATTERN) String phone,
            @NotNull @Valid Proof proof
    ) {}

    record PhoneLogin(@NotNull @Pattern(regexp = PHONE_PATTERN) String phone, @NotNull @Valid Proof proof) {}
    record EmailRecovery(@NotBlank @Email @Size(max = 254) String email,
                         @NotBlank @Size(min = 8, max = 72) String newPassword,
                         @NotNull @Valid Proof proof) {}
}
