package com.pennypilot.controller;

import com.pennypilot.entity.User;
import com.pennypilot.entity.AccountType;
import com.pennypilot.dto.CreateAccountRequest;
import com.pennypilot.repository.AccountRepository;
import com.pennypilot.service.AccountService;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import com.pennypilot.repository.UserRepository;
import com.pennypilot.security.AuthSessions;
import com.pennypilot.security.AuthenticatorService;
import com.pennypilot.service.UserService;
import com.pennypilot.service.TwilioVerification;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/profile")
public class ProfileController {
    private final UserRepository users;
    private final AuthSessions sessions;
    private final AuthenticatorService authenticator;
    private final PasswordEncoder passwords;
    private final EntityManager entityManager;
    private final TwilioVerification verification;

    private final AccountRepository accounts;
    private final AccountService accountService;

    public ProfileController(UserRepository users, AuthSessions sessions, AuthenticatorService authenticator, PasswordEncoder passwords, EntityManager entityManager, TwilioVerification verification,
                             AccountRepository accounts, AccountService accountService) {
        this.accounts = accounts;
        this.accountService = accountService;
        this.users = users;
        this.sessions = sessions;
        this.authenticator = authenticator;
        this.passwords = passwords;
        this.entityManager = entityManager;
        this.verification = verification;
    }

    record Profile(String id, String name, String email, String phone, boolean passwordEnabled, boolean googleLinked,
                   boolean supabaseLinked, boolean onboarded, String currency, String reimbursementMode,
                   boolean hideBalances) {
        Profile(User user) {
            this(user.getId().toString(), user.getName(), user.getEmail(), user.getVerifiedPhone(), user.getPasswordHash() != null, user.getGoogleSubject() != null,
                    user.getSupabaseSubject() != null, user.isOnboarded(), user.getLedgerCurrency(),
                    user.getReimbursementMode(), user.isHideBalances());
        }
    }

    record Preferences(@NotBlank @Size(max=100) String name,
                       @NotNull @Pattern(regexp="CASH_BASED|PERSONAL_SHARE") String reimbursementMode,
                       @NotNull Boolean hideBalances) {}
    record Setup(@Valid @NotNull Preferences preferences,
                 @NotNull @Pattern(regexp="INR|USD|EUR|GBP|AED") String currency,
                 @NotBlank @Size(max=100) String bankName,
                 @NotNull @DecimalMin("0.00") @Digits(integer=17,fraction=2) BigDecimal bankBalance,
                 @NotNull @DecimalMin("0.00") @Digits(integer=17,fraction=2) BigDecimal cashBalance) {}

    @PostMapping("/onboarding")
    @Transactional
    public Profile onboard(Authentication auth, @Valid @RequestBody Setup input) {
        User user = locked(auth);
        // A retry after a lost response returns the committed profile without duplicating either account.
        if (user.isOnboarded()) return new Profile(user);
        if (accounts.existsByUser_Id(user.getId())) {
            user.completeSetup("INR");
        } else {
            if ("Cash".equalsIgnoreCase(input.bankName().strip()))
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a distinct bank name");
            opening(user, AccountType.BANK, input.bankName().strip(), input.bankBalance(),input.currency());
            opening(user, AccountType.CASH, "Cash", input.cashBalance(),input.currency());
            user.completeSetup(input.currency());
        }
        return updatePreferences(user, input.preferences());
    }

    private void opening(User user, AccountType type, String name, BigDecimal balance,String currency) {
        var request = new CreateAccountRequest();
        request.setName(name);
        request.setType(type);
        request.setInitialBalance(balance);
        request.setCurrency(currency);
        accountService.createAccount(user.getId(), request);
    }

    @PatchMapping("/preferences")
    @Transactional
    public Profile preferences(Authentication auth, @Valid @RequestBody Preferences input) {
        return updatePreferences(locked(auth), input);
    }

    private Profile updatePreferences(User user, Preferences preferences) {
        user.setName(preferences.name().strip());
        user.preferences(preferences.reimbursementMode(), preferences.hideBalances());
        return new Profile(user);
    }

    record Rename(@NotBlank @Size(max = 100) String name) {}
    record ChangePassword(@NotBlank @Size(max = 72) String currentPassword,
                          @NotBlank @Size(min = 8, max = 72) String newPassword) {}

    @GetMapping
    public Profile profile(Authentication auth) {
        return users.findById((Long) auth.getPrincipal()).map(Profile::new).orElseThrow(ProfileController::missing);
    }

    @PatchMapping
    @Transactional
    public Profile rename(Authentication auth, @Valid @RequestBody Rename request) {
        User user = locked(auth);
        user.setName(request.name().trim());
        return new Profile(user);
    }

    @PostMapping("/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void changePassword(Authentication auth, @Valid @RequestBody ChangePassword request) {
        if(authenticator.status((Long)auth.getPrincipal()).enabled()) authenticator.requireRecent((Long)auth.getPrincipal(),(UUID)auth.getDetails());
        User user = locked(auth);
        UserService.validateRegistrationPassword(request.currentPassword());
        UserService.validateRegistrationPassword(request.newPassword());
        if (user.getPasswordHash() == null || !passwords.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Current password is incorrect");
        }
        user.setPasswordHash(passwords.encode(request.newPassword()));
        sessions.closeAll(user.getId());
    }

    record ChangeEmail(@jakarta.validation.constraints.Email @NotBlank @Size(max = 254) String email,
                       @NotBlank @jakarta.validation.constraints.Pattern(regexp = TwilioVerification.SID_PATTERN) String verificationId,
                       @NotBlank @jakarta.validation.constraints.Pattern(regexp = "[0-9]{6}") String code,
                       @NotBlank @Size(max = 72) String currentPassword) {}

    @PostMapping("/email")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void changeEmail(Authentication auth, @Valid @RequestBody ChangeEmail request) {
        if(authenticator.status((Long)auth.getPrincipal()).enabled()) authenticator.requireRecent((Long)auth.getPrincipal(),(UUID)auth.getDetails());
        User user = locked(auth);
        UserService.validateRegistrationPassword(request.currentPassword());
        if (user.getPasswordHash() == null || !passwords.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Current password is incorrect");
        }
        if (user.getSupabaseSubject() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Linked email changes require a coordinated update");
        }
        String email = UserService.normalizeEmail(request.email());
        verification.check("email", email, request.verificationId(), request.code());
        if (!email.equalsIgnoreCase(user.getEmail()) && users.existsByEmailIgnoreCase(email)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email already registered");
        }
        user.setEmail(email);
        // The old Google identity remains bound to the same account. Require re-authentication.
        sessions.closeAll(user.getId());
    }

    record ChangePhone(@NotBlank @jakarta.validation.constraints.Pattern(regexp = "\\+[1-9][0-9]{7,14}") String phone,
                       @NotBlank @jakarta.validation.constraints.Pattern(regexp = TwilioVerification.SID_PATTERN) String oldVerificationId,
                       @NotBlank @jakarta.validation.constraints.Pattern(regexp = "[0-9]{6}") String oldCode,
                       @NotBlank @jakarta.validation.constraints.Pattern(regexp = TwilioVerification.SID_PATTERN) String newVerificationId,
                       @NotBlank @jakarta.validation.constraints.Pattern(regexp = "[0-9]{6}") String newCode) {}

    @PostMapping("/phone")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void changePhone(Authentication auth, @Valid @RequestBody ChangePhone request) {
        if(authenticator.status((Long)auth.getPrincipal()).enabled()) authenticator.requireRecent((Long)auth.getPrincipal(),(UUID)auth.getDetails());
        User user = locked(auth);
        if (user.getVerifiedPhone() == null) throw new ResponseStatusException(HttpStatus.CONFLICT, "No verified phone is linked");
        if (user.getVerifiedPhone().equals(request.phone())) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a different phone number");
        verification.check("sms", user.getVerifiedPhone(), request.oldVerificationId(), request.oldCode());
        verification.check("sms", request.phone(), request.newVerificationId(), request.newCode());
        if (users.findByVerifiedPhone(request.phone()).isPresent()) throw new ResponseStatusException(HttpStatus.CONFLICT, "Phone number already registered");
        user.setVerifiedPhone(request.phone());
        sessions.closeAll(user.getId());
    }

    @GetMapping("/sessions")
    public List<AuthSessions.Session> sessions(Authentication auth) {
        return sessions.list((Long) auth.getPrincipal(), (UUID) auth.getDetails());
    }

    @DeleteMapping("/sessions/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void endSession(Authentication auth, @PathVariable UUID id) {
        if(authenticator.status((Long)auth.getPrincipal()).enabled()) authenticator.requireRecent((Long)auth.getPrincipal(),(UUID)auth.getDetails());
        sessions.close((Long) auth.getPrincipal(), id);
        authenticator.sessionRevoked((Long)auth.getPrincipal(),(UUID)auth.getDetails());
    }

    private User locked(Authentication auth) {
        User user = entityManager.find(User.class, auth.getPrincipal(), LockModeType.PESSIMISTIC_WRITE);
        if (user == null) throw missing();
        return user;
    }

    private static ResponseStatusException missing() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Account not found");
    }
}
