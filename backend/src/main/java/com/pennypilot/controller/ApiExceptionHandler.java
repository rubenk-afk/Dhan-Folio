package com.pennypilot.controller;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import java.util.Map;

@RestControllerAdvice
public class ApiExceptionHandler {
    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<Map<String,String>> integrityConflict() {
        return ResponseEntity.status(409).body(Map.of("error", "The request conflicts with existing data"));
    }
    @ExceptionHandler(PessimisticLockingFailureException.class)
    ResponseEntity<Map<String,String>> busy() {
        return ResponseEntity.status(409).body(Map.of("error", "Concurrent change; retry using the same client request ID"));
    }
}
