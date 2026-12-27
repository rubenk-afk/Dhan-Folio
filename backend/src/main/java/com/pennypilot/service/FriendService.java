
package com.pennypilot.service;

import com.pennypilot.dto.FriendRequest;
import com.pennypilot.dto.FriendResponse;
import com.pennypilot.entity.Friend;
import com.pennypilot.entity.User;
import com.pennypilot.repository.FriendRepository;
import com.pennypilot.repository.UserRepository;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Locale;
import java.util.Objects;

@Service
public class FriendService {

    private final FriendRepository friendRepository;
    private final UserRepository userRepository;

    public FriendService(
            FriendRepository friendRepository,
            UserRepository userRepository) {

        this.friendRepository = friendRepository;
        this.userRepository = userRepository;
    }

    // CREATE FRIEND

    @Transactional
    public FriendResponse createFriend(
            Long userId,
            FriendRequest request) {

        User user = userRepository.findById(userId)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.UNAUTHORIZED,
                                "User not found"
                        )
                );

        Friend friend = new Friend();
        friend.setOwner(user);

        applyDetails(friend, userId, request);

        return toResponse(friendRepository.save(friend));
    }

    // GET ALL ACTIVE FRIENDS

    @Transactional(readOnly = true)
    public List<FriendResponse> getFriends(Long userId) {

        return friendRepository
                .findByOwner_IdAndArchivedFalseOrderByNameAsc(userId)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    // GET ONE FRIEND

    @Transactional(readOnly = true)
    public FriendResponse getFriend(
            Long userId,
            Long friendId) {

        return toResponse(findOwnedFriend(userId, friendId));
    }

    // UPDATE FRIEND

    @Transactional
    public FriendResponse updateFriend(
            Long userId,
            Long friendId,
            FriendRequest request) {

        Friend friend = findOwnedFriend(userId, friendId);

        applyDetails(friend, userId, request);

        return toResponse(friendRepository.save(friend));
    }

    // ARCHIVE FRIEND (SOFT DELETE)

    @Transactional
    public void archiveFriend(
            Long userId,
            Long friendId) {

        Friend friend = findOwnedFriend(userId, friendId);

        friend.setArchived(true);
    }

    // OWNERSHIP CHECK

    private Friend findOwnedFriend(
            Long userId,
            Long friendId) {

        return friendRepository
                .findByIdAndOwner_IdAndArchivedFalse(
                        friendId,
                        userId
                )
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Friend not found"
                        )
                );
    }

    // NORMALIZE AND VALIDATE DETAILS

    private void applyDetails(
            Friend friend,
            Long userId,
            FriendRequest request) {

        String name = request.name() == null
                ? ""
                : request.name().trim();

        if (name.isBlank() || name.length() > 120) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid friend name"
            );
        }

        String email = normalizeEmail(request.email());
        String phone = normalizePhone(request.phone());

        if (phone != null &&
                !phone.matches("\\+?[0-9]{7,15}")) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid phone number"
            );
        }

        if (email != null) {
            friendRepository
                    .findByOwner_IdAndEmailAndArchivedFalse(
                            userId, email
                    )
                    .filter(existing ->
                            !Objects.equals(
                                    existing.getId(),
                                    friend.getId()
                            )
                    )
                    .ifPresent(existing -> {
                        throw new ResponseStatusException(
                                HttpStatus.CONFLICT,
                                "Friend email already exists"
                        );
                    });
        }

        if (phone != null) {
            friendRepository
                    .findByOwner_IdAndPhoneAndArchivedFalse(
                            userId, phone
                    )
                    .filter(existing ->
                            !Objects.equals(
                                    existing.getId(),
                                    friend.getId()
                            )
                    )
                    .ifPresent(existing -> {
                        throw new ResponseStatusException(
                                HttpStatus.CONFLICT,
                                "Friend phone already exists"
                        );
                    });
        }

        friend.setName(name);
        friend.setEmail(email);
        friend.setPhone(phone);
    }

    private String normalizeEmail(String email) {

        if (email == null || email.isBlank()) {
            return null;
        }

        return email.trim().toLowerCase(Locale.ROOT);
    }

    private String normalizePhone(String phone) {

        if (phone == null || phone.isBlank()) {
            return null;
        }

        return phone.replaceAll("[\\s()-]", "");
    }

    private FriendResponse toResponse(Friend friend) {

        return new FriendResponse(
                friend.getId(),
                friend.getName(),
                friend.getEmail(),
                friend.getPhone(),
                friend.getCreatedAt(),
                friend.getUpdatedAt()
        );
    }
}
