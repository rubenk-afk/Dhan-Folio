package com.pennypilot.repository;

import com.pennypilot.entity.Friend;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface FriendRepository extends JpaRepository<Friend, Long> {

    List<Friend> findByOwner_IdAndArchivedFalseOrderByNameAsc(Long userId);

    Optional<Friend> findByIdAndOwner_IdAndArchivedFalse(
            Long friendId, Long userId
    );

    Optional<Friend> findByOwner_IdAndEmailAndArchivedFalse(
            Long userId, String email
    );

    Optional<Friend> findByOwner_IdAndPhoneAndArchivedFalse(
            Long userId, String phone
    );
}