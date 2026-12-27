
package com.pennypilot.service;

import com.pennypilot.dto.CreateCategoryRequest;
import com.pennypilot.entity.Category;
import com.pennypilot.entity.TransactionType;
import com.pennypilot.entity.User;
import com.pennypilot.repository.CategoryRepository;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.pennypilot.dto.CategoryResponse;
import java.util.List;

@Service
public class CategoryService {

    private final CategoryRepository categoryRepository;
    private final jakarta.persistence.EntityManager entityManager;

    public CategoryService(
            CategoryRepository categoryRepository,
            jakarta.persistence.EntityManager entityManager) {

        this.categoryRepository = categoryRepository;
        this.entityManager = entityManager;
    }

    @Transactional
    public Long createCategory(
            Long userId,
            CreateCategoryRequest request) {

        User user = lockUser(userId);

        // 2. Validate category type
        TransactionType type = request.getType();

        if (type != TransactionType.INCOME &&
                type != TransactionType.EXPENSE) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Categories must be INCOME or EXPENSE"
            );
        }

        // 3. Clean the category name
        String name = request.getName().trim();

        // 4. Prevent duplicate categories
        boolean exists = categoryRepository
                .existsByUser_IdAndNameIgnoreCaseAndType(
                        userId,
                        name,
                        type
                );

        if (exists) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Category already exists"
            );
        }

        // 5. Create and save category
        Category category = new Category();

        category.setName(name);
        category.setType(type);
        category.setUser(user);

        Category savedCategory =
                categoryRepository.save(category);

        return savedCategory.getId();
    }

    @Transactional(readOnly = true)
    public List<CategoryResponse> getUserCategories(Long userId) {

        List<Category> categories =
                categoryRepository.findByUser_IdAndArchivedFalse(userId);

        return categories.stream()
                .map(category -> new CategoryResponse(
                        category.getId(),
                        category.getName(),
                        category.getType()
                ))
                .toList();
    }

    @Transactional
    public void renameCategory(Long userId, Long categoryId, String name) {
        lockUser(userId);
        var category = categoryRepository.findByIdAndUser_Id(categoryId, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Category not found"));
        String trimmed = name.trim();
        if (category.isArchived()) throw new ResponseStatusException(HttpStatus.CONFLICT, "Archived category cannot be renamed");
        if (!trimmed.equalsIgnoreCase(category.getName()) &&
                categoryRepository.existsByUser_IdAndNameIgnoreCaseAndType(userId, trimmed, category.getType())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Category already exists");
        }
        category.setName(trimmed);
    }

    private User lockUser(Long userId) {
        User user = entityManager.find(User.class, userId, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        if (user == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "User not found");
        return user;
    }

    @Transactional
    public void archiveCategory(Long userId, Long categoryId) {
        lockUser(userId);
        Category category = categoryRepository
                .findByIdAndUser_Id(categoryId, userId)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Category not found"
                        )
                );

        category.setArchived(true);
    }

}
