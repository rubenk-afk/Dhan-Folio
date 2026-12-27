
package com.pennypilot.repository;

import com.pennypilot.entity.GroupMember;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface GroupMemberRepository
        extends JpaRepository<GroupMember, Long> {

    List<GroupMember>
    findByExpenseGroup_IdAndActiveTrue(
            Long groupId
    );

    Optional<GroupMember>
    findByExpenseGroup_IdAndFriend_Id(
            Long groupId,
            Long friendId
    );

    Optional<GroupMember>
    findByIdAndExpenseGroup_IdAndActiveTrue(
            Long memberId,
            Long groupId
    );

    boolean existsByExpenseGroup_IdAndFriend_IdAndActiveTrue(
            Long groupId,
            Long friendId
    );
}
