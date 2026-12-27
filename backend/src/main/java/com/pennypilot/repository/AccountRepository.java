
package com.pennypilot.repository;

import com.pennypilot.entity.Account;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AccountRepository
        extends JpaRepository<Account, Long> {

    boolean existsByUser_Id(Long userId);

    boolean existsByIdAndUser_Id(Long id, Long userId);

    List<Account> findByUser_IdAndArchivedFalse(Long userId);

    List<Account> findByUser_IdAndArchivedTrue(Long userId);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    Optional<Account> findByIdAndUser_Id(
            Long accountId,
            Long userId
    );
}
