
package com.pennypilot.repository;

import com.pennypilot.entity.ExpenseGroup;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ExpenseGroupRepository
        extends JpaRepository<ExpenseGroup, Long> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select g from ExpenseGroup g where g.id = :groupId and g.owner.id = :userId and g.archived = false")
    java.util.Optional<ExpenseGroup> lockOwnedGroup(@org.springframework.data.repository.query.Param("groupId") Long groupId, @org.springframework.data.repository.query.Param("userId") Long userId);


    List<ExpenseGroup>
    findByOwner_IdAndArchivedFalseOrderByCreatedAtDesc(
            Long userId
    );

    Optional<ExpenseGroup>
    findByIdAndOwner_IdAndArchivedFalse(
            Long groupId,
            Long userId
    );
}
