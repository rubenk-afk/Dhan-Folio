
package com.pennypilot.repository;

import com.pennypilot.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findBySupabaseIssuerAndSupabaseSubject(String issuer, String subject);

    boolean existsByIdAndOnboardedTrue(Long id);

    boolean existsByEmailIgnoreCase(String email);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select u from User u where u.email = :email")
    java.util.Optional<User> lockByLoginEmail(@org.springframework.data.repository.query.Param("email") String email);

    Optional<User> findByEmailIgnoreCase(String email);

    Optional<User> findByVerifiedPhone(String verifiedPhone);

    Optional<User> findByGoogleSubject(String googleSubject);
}
