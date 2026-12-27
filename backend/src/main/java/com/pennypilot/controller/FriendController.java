
package com.pennypilot.controller;

import com.pennypilot.dto.FriendRequest;
import com.pennypilot.dto.FriendResponse;
import com.pennypilot.service.FriendService;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/friends")
public class FriendController {

    private final FriendService friendService;

    public FriendController(FriendService friendService) {
        this.friendService = friendService;
    }

    // CREATE FRIEND

    @PostMapping
    public ResponseEntity<FriendResponse> createFriend(
            @Valid @RequestBody FriendRequest request,
            Authentication authentication) {

        Long userId = (Long) authentication.getPrincipal();

        FriendResponse response =
                friendService.createFriend(userId, request);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(response);
    }

    // GET ALL FRIENDS

    @GetMapping
    public List<FriendResponse> getFriends(
            Authentication authentication) {

        Long userId = (Long) authentication.getPrincipal();

        return friendService.getFriends(userId);
    }

    // GET FRIEND DETAILS

    @GetMapping("/{friendId}")
    public FriendResponse getFriend(
            @PathVariable Long friendId,
            Authentication authentication) {

        Long userId = (Long) authentication.getPrincipal();

        return friendService.getFriend(userId, friendId);
    }

    // UPDATE FRIEND

    @PutMapping("/{friendId}")
    public FriendResponse updateFriend(
            @PathVariable Long friendId,
            @Valid @RequestBody FriendRequest request,
            Authentication authentication) {

        Long userId = (Long) authentication.getPrincipal();

        return friendService.updateFriend(
                userId, friendId, request
        );
    }

    // ARCHIVE FRIEND

    @DeleteMapping("/{friendId}")
    public ResponseEntity<Void> archiveFriend(
            @PathVariable Long friendId,
            Authentication authentication) {

        Long userId = (Long) authentication.getPrincipal();

        friendService.archiveFriend(userId, friendId);

        return ResponseEntity.noContent().build();
    }
}
