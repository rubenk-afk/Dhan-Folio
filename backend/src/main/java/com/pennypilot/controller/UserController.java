
package com.pennypilot.controller;

import com.pennypilot.dto.RegisterRequest;
import com.pennypilot.service.UserService;
import jakarta.validation.Valid;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@ConditionalOnProperty(name = "app.fixtures.unverified-registration", havingValue = "true")
@RequestMapping("/api/users")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @PostMapping
    public ResponseEntity<Map<String, Long>> registerUser(
            @Valid @RequestBody RegisterRequest request) {

        Long userId = userService.registerUser(request);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(Map.of("id", userId));
    }
}
