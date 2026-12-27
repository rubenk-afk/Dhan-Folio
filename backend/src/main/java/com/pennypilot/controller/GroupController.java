
package com.pennypilot.controller;

import com.pennypilot.dto.AddGroupMemberRequest;
import com.pennypilot.dto.GroupMemberResponse;
import com.pennypilot.dto.GroupRequest;
import com.pennypilot.dto.GroupResponse;

import com.pennypilot.service.GroupService;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/groups")
public class GroupController {

    private final GroupService groupService;

    public GroupController(GroupService groupService) {
        this.groupService = groupService;
    }

    // CREATE GROUP

    @PostMapping
    public ResponseEntity<GroupResponse> createGroup(
            @Valid @RequestBody GroupRequest request,
            Authentication authentication) {

        Long userId =
                (Long) authentication.getPrincipal();

        GroupResponse response =
                groupService.createGroup(userId, request);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(response);
    }

    // GET ALL GROUPS

    @GetMapping
    public List<GroupResponse> getGroups(
            Authentication authentication) {

        Long userId =
                (Long) authentication.getPrincipal();

        return groupService.getGroups(userId);
    }

    // GET GROUP DETAILS

    @GetMapping("/{groupId}")
    public GroupResponse getGroup(
            @PathVariable Long groupId,
            Authentication authentication) {

        Long userId =
                (Long) authentication.getPrincipal();

        return groupService.getGroup(userId, groupId);
    }

    // UPDATE GROUP

    @PutMapping("/{groupId}")
    public GroupResponse updateGroup(
            @PathVariable Long groupId,
            @Valid @RequestBody GroupRequest request,
            Authentication authentication) {

        Long userId =
                (Long) authentication.getPrincipal();

        return groupService.updateGroup(
                userId,
                groupId,
                request
        );
    }

    // ARCHIVE GROUP

    @DeleteMapping("/{groupId}")
    public ResponseEntity<Void> archiveGroup(
            @PathVariable Long groupId,
            Authentication authentication) {

        Long userId =
                (Long) authentication.getPrincipal();

        groupService.archiveGroup(userId, groupId);

        return ResponseEntity.noContent().build();
    }

    // ADD GROUP MEMBER

    @PostMapping("/{groupId}/members")
    public ResponseEntity<GroupMemberResponse> addMember(
            @PathVariable Long groupId,
            @Valid @RequestBody AddGroupMemberRequest request,
            Authentication authentication) {

        Long userId =
                (Long) authentication.getPrincipal();

        GroupMemberResponse response =
                groupService.addMember(
                        userId,
                        groupId,
                        request
                );

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(response);
    }

    // GET GROUP MEMBERS

    @GetMapping("/{groupId}/members")
    public List<GroupMemberResponse> getMembers(
            @PathVariable Long groupId,
            Authentication authentication) {

        Long userId =
                (Long) authentication.getPrincipal();

        return groupService.getMembers(userId, groupId);
    }

    // REMOVE GROUP MEMBER

    @DeleteMapping("/{groupId}/members/{memberId}")
    public ResponseEntity<Void> removeMember(
            @PathVariable Long groupId,
            @PathVariable Long memberId,
            Authentication authentication) {

        Long userId =
                (Long) authentication.getPrincipal();

        groupService.removeMember(
                userId,
                groupId,
                memberId
        );

        return ResponseEntity.noContent().build();
    }
}
