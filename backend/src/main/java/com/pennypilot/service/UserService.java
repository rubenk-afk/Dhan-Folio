
package com.pennypilot.service;

import com.pennypilot.dto.RegisterRequest;
import com.pennypilot.entity.User;
import com.pennypilot.repository.UserRepository;
import com.pennypilot.security.AuthSessions;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import com.pennypilot.dto.LoginRequest;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

@Service
public class UserService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthSessions sessions;

    public UserService(UserRepository userRepository,
                       PasswordEncoder passwordEncoder, AuthSessions sessions) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.sessions = sessions;
    }

    public Long registerUser(RegisterRequest request) {
        validateRegistrationPassword(request.getPassword());
        String email = normalizeEmail(request.getEmail());

        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Email is already registered"
            );
        }

        String hashedPassword =
                passwordEncoder.encode(request.getPassword());

        User user = new User(
                request.getName(),
                email,
                hashedPassword
        );

        User savedUser = userRepository.save(user);

        return savedUser.getId();
    }

    public static void validateRegistrationPassword(String password) {
        if (password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password exceeds 72 UTF-8 bytes");
        }
    }

    public static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    public Long registerVerifiedPhone(String name, String phone) {
        return userRepository.save(User.forVerifiedPhone(name.trim(), phone)).getId();
    }

    public Long findVerifiedPhoneAccount(String phone) {
        return userRepository.findByVerifiedPhone(phone).map(User::getId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No account uses this phone"));
    }

    @Transactional
    public Long verifyLogin(LoginRequest request) {
        if (request.getPassword().getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password");
        }

        String email = normalizeEmail(request.getEmail());

        User user = userRepository.lockByLoginEmail(email)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED,
                        "Invalid email or password"
                ));

        if (user.getPasswordHash() == null || !passwordEncoder.matches(
                request.getPassword(),
                user.getPasswordHash())) {

            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Invalid email or password"
            );
        }

        return user.getId();
    }

    @Transactional
    public void resetVerifiedEmailPassword(String email, String next) {
        var user = userRepository.lockByLoginEmail(normalizeEmail(email))
                .filter(account -> account.getPasswordHash() != null)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No password account uses this email"));
        user.setPasswordHash(passwordEncoder.encode(next));
        sessions.closeAll(user.getId());
    }
}
