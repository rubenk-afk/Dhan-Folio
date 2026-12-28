package com.pennypilot.controller;

import com.pennypilot.security.AuthenticatorService;
import com.pennypilot.service.PrivacyExportService;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PrivacyController {
    private final AuthenticatorService authenticator;
    private final PrivacyExportService exports;
    public PrivacyController(AuthenticatorService authenticator,PrivacyExportService exports){
        this.authenticator=authenticator;this.exports=exports;
    }
    @GetMapping("/api/privacy/export")
    public ResponseEntity<Map<String,Object>> export(Authentication auth){
        long user=(Long)auth.getPrincipal();
        authenticator.requireRecent(user,(UUID)auth.getDetails());
        String name="Dhan-Folio-export-"+LocalDate.now(ZoneOffset.UTC)+".json";
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON)
                .header(HttpHeaders.CACHE_CONTROL,"no-store")
                .header(HttpHeaders.PRAGMA,"no-cache")
                .header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=\""+name+"\"")
                .header("X-Content-Type-Options","nosniff")
                .body(exports.export(user));
    }
}
