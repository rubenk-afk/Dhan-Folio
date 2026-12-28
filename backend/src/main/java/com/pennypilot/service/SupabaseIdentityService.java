package com.pennypilot.service;

import com.pennypilot.entity.User;
import com.pennypilot.repository.UserRepository;
import com.pennypilot.security.JwtService;
import com.pennypilot.security.LoginMfa;
import com.pennypilot.service.SupabaseAuthClient.Identity;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class SupabaseIdentityService {
    private final UserRepository users;
    private final JwtService jwt;
    private final LoginMfa mfa;
    private final EntityManager entities;

    public SupabaseIdentityService(UserRepository users, JwtService jwt, EntityManager entities,LoginMfa mfa) {
        this.users = users;
        this.jwt = jwt;
        this.mfa=mfa;
        this.entities = entities;
    }

    // Verify with Supabase before opening a MySQL transaction.
    @Transactional
    public Map<String, String> signIn(Identity identity, boolean codeVerified) {
        long user=resolve(identity, codeVerified);
        var challenge=mfa.begin(user,"legacy");
        return challenge==null?Map.of("accessToken", jwt.generateToken(user), "tokenType", "Bearer"):challenge;
    }

    @Transactional
    public long resolve(Identity identity, boolean codeVerified) {
        User user = users.findBySupabaseIssuerAndSupabaseSubject(identity.issuer(), identity.subject())
                .orElseGet(() -> {
                    if (!codeVerified) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
                    // A matching email is not authority to take over an existing ledger.
                    if (users.existsByEmailIgnoreCase(identity.email())) throw conflict();
                    User created = new User(identity.name(), identity.email(), null);
                    created.bindSupabase(identity.issuer(), identity.subject());
                    return users.saveAndFlush(created);
                });
        if (!identity.email().equalsIgnoreCase(user.getEmail())) throw conflict();
        return user.getId();
    }

    public String emailForLink(long userId) {
        var user = users.findById(userId).orElseThrow(SupabaseIdentityService::conflict);
        if (user.getEmail() == null || user.getSupabaseSubject() != null) throw conflict();
        return UserService.normalizeEmail(user.getEmail());
    }

    @Transactional
    public void link(long userId, Identity identity) {
        User user = entities.find(User.class, userId, LockModeType.PESSIMISTIC_WRITE);
        if (user == null || user.getSupabaseSubject() != null
                || !identity.email().equalsIgnoreCase(user.getEmail())
                || users.findBySupabaseIssuerAndSupabaseSubject(identity.issuer(), identity.subject()).isPresent()) {
            throw conflict();
        }
        user.bindSupabase(identity.issuer(), identity.subject());
    }

    private static ResponseStatusException conflict() {
        return new ResponseStatusException(HttpStatus.CONFLICT);
    }
}
