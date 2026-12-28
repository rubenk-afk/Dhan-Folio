package com.pennypilot.service;

import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier;
import com.google.api.client.googleapis.javanet.GoogleNetHttpTransport;
import com.google.api.client.json.gson.GsonFactory;
import com.pennypilot.entity.User;
import com.pennypilot.repository.UserRepository;
import com.pennypilot.security.JwtService;
import com.pennypilot.security.LoginMfa;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.time.Instant;
import java.util.List;
import java.util.Map;

@Service
public class GoogleIdentityService {
    private final GoogleIdTokenVerifier verifier;
    private final UserRepository users;
    private final JwtService jwt;
    private final LoginMfa mfa;
    private final JdbcClient jdbc;
    private final EntityManager entityManager;

    public GoogleIdentityService(@Value("${app.google.client-id:}") String clientId, UserRepository users,
                                 JwtService jwt, JdbcClient jdbc, EntityManager entityManager,LoginMfa mfa)
            throws GeneralSecurityException, IOException {
        this.users = users;
        this.jwt = jwt;
        this.mfa=mfa;
        this.jdbc = jdbc;
        this.entityManager = entityManager;
        this.verifier = clientId.isBlank() ? null : new GoogleIdTokenVerifier.Builder(
                GoogleNetHttpTransport.newTrustedTransport(), GsonFactory.getDefaultInstance())
                .setAudience(List.of(clientId)).build();
    }

    public record Assertion(String subject, String email, String name, JwtService.GoogleChallenge nonce) {}

    public String challenge(Long ownerId) {
        requireConfigured();
        return jwt.googleChallenge(ownerId);
    }

    public Assertion verify(String idToken, Long ownerId) {
        requireConfigured();
        GoogleIdToken token;
        try {
            token = verifier.verify(idToken);
        } catch (IllegalArgumentException | GeneralSecurityException ex) {
            throw invalid();
        } catch (IOException ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Google sign-in could not be verified");
        }
        if (token == null) throw invalid();
        var payload = token.getPayload();
        if (!Boolean.TRUE.equals(payload.getEmailVerified()) || payload.getEmail() == null || !payload.getEmail().contains("@") ||
                payload.getEmail().length() > 255 || payload.getSubject() == null || payload.getSubject().isBlank() ||
                payload.getSubject().length() > 255 || !(payload.get("nonce") instanceof String nonce)) throw invalid();
        var challenge = jwt.verifyGoogleChallenge(nonce, ownerId);
        var email = UserService.normalizeEmail(payload.getEmail());
        String name = payload.get("name") instanceof String text && !text.isBlank() ? text.trim() : email.substring(0, email.indexOf('@'));
        return new Assertion(payload.getSubject(), email, name.substring(0, Math.min(100, name.length())), challenge);
    }

    @Transactional
    public Map<String, String> signIn(Assertion assertion) {
        consume(assertion.nonce());
        User user = users.findByGoogleSubject(assertion.subject()).orElseGet(() -> {
            if (users.existsByEmailIgnoreCase(assertion.email())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Sign in with your existing account to link Google");
            }
            var created = new User(assertion.name(), assertion.email(), null);
            created.setGoogleSubject(assertion.subject());
            return users.saveAndFlush(created);
        });
        var challenge=mfa.begin(user.getId(),"legacy");
        return challenge==null?Map.of("accessToken", jwt.generateToken(user.getId()), "tokenType", "Bearer", "email", user.getEmail()):challenge;
    }

    @Transactional
    public void link(long userId, Assertion assertion) {
        consume(assertion.nonce());
        User user = entityManager.find(User.class, userId, LockModeType.PESSIMISTIC_WRITE);
        if (user == null) throw invalid();
        if (assertion.subject().equals(user.getGoogleSubject())) return;
        if (user.getGoogleSubject() != null || user.getEmail() == null ||
                !assertion.email().equalsIgnoreCase(user.getEmail()) || users.findByGoogleSubject(assertion.subject()).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Choose the Google account with your Dhan Folio email address");
        }
        user.setGoogleSubject(assertion.subject());
    }

    private void consume(JwtService.GoogleChallenge challenge) {
        if (!challenge.expiry().isAfter(Instant.now())) throw invalid();
        var old = jdbc.sql("SELECT id FROM google_signin_challenges WHERE expires_at <= :now ORDER BY expires_at, id LIMIT 100")
                .param("now", Instant.now().getEpochSecond()).query(String.class).list();
        if (!old.isEmpty()) jdbc.sql("DELETE FROM google_signin_challenges WHERE id IN (:old)").param("old", old).update();
        try {
            jdbc.sql("INSERT INTO google_signin_challenges (id, expires_at) VALUES (:id, :expires)")
                    .param("id", challenge.id()).param("expires", challenge.expiry().getEpochSecond()).update();
        } catch (DuplicateKeyException used) {
            throw invalid();
        }
    }

    private void requireConfigured() {
        if (verifier == null) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Google sign-in is unavailable");
    }

    private static ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Google credential is invalid or expired");
    }
}
