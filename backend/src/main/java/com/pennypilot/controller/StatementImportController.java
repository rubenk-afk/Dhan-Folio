package com.pennypilot.controller;

import com.pennypilot.service.StatementImportService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/statements")
public class StatementImportController {
    private final StatementImportService imports;
    public StatementImportController(StatementImportService imports){this.imports=imports;}
    @PostMapping("/review")
    public ResponseEntity<StatementImportService.Preview> review(Authentication auth,
            @RequestBody StatementImportService.Input input){
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL,"no-store")
                .body(imports.preview((Long)auth.getPrincipal(),input));
    }
    @PostMapping("/confirm")
    public ResponseEntity<StatementImportService.Result> confirm(Authentication auth,
            @RequestBody StatementImportService.Confirm input){
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL,"no-store")
                .body(imports.confirm((Long)auth.getPrincipal(),input));
    }
    @PostMapping("/match")
    public ResponseEntity<StatementImportService.MatchResult> match(Authentication auth,
            @RequestBody StatementImportService.Match input){
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL,"no-store")
                .body(imports.match((Long)auth.getPrincipal(),input));
    }
    @PostMapping("/unmatch")
    public ResponseEntity<StatementImportService.UnmatchResult> unmatch(Authentication auth,
            @RequestBody StatementImportService.Unmatch input){
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL,"no-store")
                .body(imports.unmatch((Long)auth.getPrincipal(),input));
    }
    @PostMapping("/relink")
    public ResponseEntity<StatementImportService.MatchResult> relink(Authentication auth,
            @RequestBody StatementImportService.Relink input){
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL,"no-store")
                .body(imports.relink((Long)auth.getPrincipal(),input));
    }
}
