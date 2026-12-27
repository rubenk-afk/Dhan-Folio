
package com.pennypilot.repository;

import com.pennypilot.entity.Category;
import com.pennypilot.entity.TransactionType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CategoryRepository
        extends JpaRepository<Category, Long> {

    // Get all active categories belonging to a user
    List<Category> findByUser_IdAndArchivedFalse(Long userId);

    // Get a category only if it belongs to the user
    Optional<Category> findByIdAndUser_Id(
            Long categoryId,
            Long userId
    );

    // Check whether the user already has this category
    boolean existsByUser_IdAndNameIgnoreCaseAndType(
            Long userId,
            String name,
            TransactionType type
    );
}
