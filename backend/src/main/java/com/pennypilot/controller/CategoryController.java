
package com.pennypilot.controller;

import com.pennypilot.dto.CreateCategoryRequest;
import com.pennypilot.service.CategoryService;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import com.pennypilot.dto.CategoryResponse;
import java.util.List;

import java.util.Map;

@RestController
@RequestMapping("/api/categories")
public class CategoryController {

    private final CategoryService categoryService;

    public CategoryController(CategoryService categoryService) {
        this.categoryService = categoryService;
    }

    @PostMapping
    public ResponseEntity<Map<String, Long>> createCategory(
            @Valid @RequestBody CreateCategoryRequest request,
            Authentication authentication) {

        Long userId = (Long) authentication.getPrincipal();

        Long categoryId = categoryService.createCategory(
                userId,
                request
        );

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(Map.of("id", categoryId));
    }

    @GetMapping
    public ResponseEntity<List<CategoryResponse>> getCategories(
            Authentication authentication) {

        Long userId = (Long) authentication.getPrincipal();

        List<CategoryResponse> categories =
                categoryService.getUserCategories(userId);

        return ResponseEntity.ok(categories);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> archiveCategory(
            @PathVariable Long id,
            Authentication authentication) {

        Long userId = (Long) authentication.getPrincipal();

        categoryService.archiveCategory(userId, id);

        return ResponseEntity.noContent().build();
    }

    record RenameCategory(@jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max = 100) String name) {}

    @PatchMapping("/{id}")
    public ResponseEntity<Void> rename(@PathVariable Long id, @Valid @RequestBody RenameCategory request, Authentication auth) {
        categoryService.renameCategory((Long) auth.getPrincipal(), id, request.name());
        return ResponseEntity.noContent().build();
    }

}
