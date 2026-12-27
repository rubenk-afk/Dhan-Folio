
package com.pennypilot.service;

import com.pennypilot.dto.AddGroupMemberRequest;
import com.pennypilot.dto.GroupMemberResponse;
import com.pennypilot.dto.GroupRequest;
import com.pennypilot.dto.GroupResponse;

import com.pennypilot.entity.ExpenseGroup;
import com.pennypilot.entity.Friend;
import com.pennypilot.entity.GroupMember;
import com.pennypilot.entity.User;

import com.pennypilot.repository.ExpenseGroupRepository;
import com.pennypilot.repository.FriendRepository;
import com.pennypilot.repository.GroupMemberRepository;
import com.pennypilot.repository.UserRepository;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.Comparator;
import java.util.List;

@Service
public class GroupService {

    private final ExpenseGroupRepository groupRepository;
    private final GroupMemberRepository memberRepository;
    private final FriendRepository friendRepository;
    private final UserRepository userRepository;

    public GroupService(
            ExpenseGroupRepository groupRepository,
            GroupMemberRepository memberRepository,
            FriendRepository friendRepository,
            UserRepository userRepository) {

        this.groupRepository = groupRepository;
        this.memberRepository = memberRepository;
        this.friendRepository = friendRepository;
        this.userRepository = userRepository;
    }

    // ==========================================
    // 1. CREATE GROUP
    // ==========================================

    @Transactional
    public GroupResponse createGroup(
            Long userId,
            GroupRequest request) {

        User user = userRepository.findById(userId)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.UNAUTHORIZED,
                                "User not found"
                        )
                );

        ExpenseGroup group = new ExpenseGroup();

        group.setOwner(user);
        applyGroupDetails(group, request);

        ExpenseGroup saved = groupRepository.save(group);

        return toGroupResponse(saved);
    }

    // ==========================================
    // 2. GET ALL GROUPS
    // ==========================================

    @Transactional(readOnly = true)
    public List<GroupResponse> getGroups(Long userId) {

        return groupRepository
                .findByOwner_IdAndArchivedFalseOrderByCreatedAtDesc(
                        userId
                )
                .stream()
                .map(this::toGroupResponse)
                .toList();
    }

    // ==========================================
    // 3. GET GROUP DETAILS
    // ==========================================

    @Transactional(readOnly = true)
    public GroupResponse getGroup(
            Long userId,
            Long groupId) {

        ExpenseGroup group =
                findOwnedGroup(userId, groupId);

        return toGroupResponse(group);
    }

    // ==========================================
    // 4. UPDATE GROUP
    // ==========================================

    @Transactional
    public GroupResponse updateGroup(
            Long userId,
            Long groupId,
            GroupRequest request) {

        ExpenseGroup group =
                lockOwnedGroup(userId, groupId);

        applyGroupDetails(group, request);

        groupRepository.flush();

        return toGroupResponse(group);
    }

    // ==========================================
    // 5. ARCHIVE GROUP
    // ==========================================

    @Transactional
    public void archiveGroup(
            Long userId,
            Long groupId) {

        ExpenseGroup group =
                lockOwnedGroup(userId, groupId);

        group.setArchived(true);
    }

    // ==========================================
    // 6. ADD FRIEND TO GROUP
    // ==========================================

    @Transactional
    public GroupMemberResponse addMember(
            Long userId,
            Long groupId,
            AddGroupMemberRequest request) {

        ExpenseGroup group =
                lockOwnedGroup(userId, groupId);

        Friend friend = friendRepository
                .findByIdAndOwner_IdAndArchivedFalse(
                        request.friendId(),
                        userId
                )
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Friend not found"
                        )
                );

        // Check if friend was previously added.
        GroupMember existing = memberRepository
                .findByExpenseGroup_IdAndFriend_Id(
                        groupId,
                        friend.getId()
                )
                .orElse(null);

        if (existing != null) {

            if (existing.isActive()) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Friend is already in this group"
                );
            }

            // Restore previously removed membership.
            existing.setActive(true);

            return toMemberResponse(existing);
        }

        GroupMember member = new GroupMember();

        member.setExpenseGroup(group);
        member.setFriend(friend);
        member.setActive(true);

        GroupMember saved =
                memberRepository.save(member);

        return toMemberResponse(saved);
    }

    // ==========================================
    // 7. GET GROUP MEMBERS
    // ==========================================

    @Transactional(readOnly = true)
    public List<GroupMemberResponse> getMembers(
            Long userId,
            Long groupId) {

        // Ownership verification.
        findOwnedGroup(userId, groupId);

        return memberRepository
                .findByExpenseGroup_IdAndActiveTrue(groupId)
                .stream()
                .sorted(
                        Comparator.comparing(
                                (GroupMember member) ->
                                        member.getFriend().getName(),
                                String.CASE_INSENSITIVE_ORDER
                        )
                )
                .map(this::toMemberResponse)
                .toList();
    }

    // ==========================================
    // 8. REMOVE GROUP MEMBER
    // ==========================================

    @Transactional
    public void removeMember(
            Long userId,
            Long groupId,
            Long memberId) {

        // First verify group ownership.
        lockOwnedGroup(userId, groupId);

        GroupMember member = memberRepository
                .findByIdAndExpenseGroup_IdAndActiveTrue(
                        memberId,
                        groupId
                )
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Group member not found"
                        )
                );

        // Keep membership history.
        member.setActive(false);
    }

    // ==========================================
    // 9. OWNERSHIP HELPER
    // ==========================================

    private ExpenseGroup lockOwnedGroup(Long userId, Long groupId) {
        return groupRepository.lockOwnedGroup(groupId, userId).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Group not found"));
    }

    private ExpenseGroup findOwnedGroup(
            Long userId,
            Long groupId) {

        return groupRepository
                .findByIdAndOwner_IdAndArchivedFalse(
                        groupId,
                        userId
                )
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Group not found"
                        )
                );
    }

    // ==========================================
    // 10. VALIDATE GROUP DETAILS
    // ==========================================

    private void applyGroupDetails(
            ExpenseGroup group,
            GroupRequest request) {

        String name = request.name() == null
                ? ""
                : request.name().trim();

        if (name.isBlank() || name.length() > 120) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid group name"
            );
        }

        String description = request.description();

        if (description != null) {
            description = description.trim();

            if (description.isEmpty()) {
                description = null;
            }
        }

        if (description != null &&
                description.length() > 500) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Description is too long"
            );
        }

        group.setName(name);
        group.setDescription(description);
    }

    // ==========================================
    // 11. RESPONSE MAPPERS
    // ==========================================

    private GroupResponse toGroupResponse(
            ExpenseGroup group) {

        return new GroupResponse(
                group.getId(),
                group.getName(),
                group.getDescription(),
                group.getCreatedAt(),
                group.getUpdatedAt()
        );
    }

    private GroupMemberResponse toMemberResponse(
            GroupMember member) {

        Friend friend = member.getFriend();

        return new GroupMemberResponse(
                member.getId(),
                friend.getId(),
                friend.getName(),
                friend.getEmail(),
                friend.getPhone(),
                member.getJoinedAt()
        );
    }
}
