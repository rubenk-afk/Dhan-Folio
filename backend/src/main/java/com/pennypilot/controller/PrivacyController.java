package com.pennypilot.controller;

import com.pennypilot.security.AuthenticatorService;
import com.pennypilot.service.PrivacyExportService;
import com.pennypilot.service.EncryptedBackupService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PrivacyController {
    private final AuthenticatorService authenticator;
    private final PrivacyExportService exports;
    private final EncryptedBackupService backups;
    public PrivacyController(AuthenticatorService authenticator,PrivacyExportService exports,EncryptedBackupService backups){
        this.authenticator=authenticator;this.exports=exports;this.backups=backups;
    }
    record Passphrase(@NotBlank String passphrase){}
    record PreviewInput(@NotBlank String passphrase,EncryptedBackupService.Envelope backup){}
    private static long user(Authentication auth,AuthenticatorService authenticator){
        long user=(Long)auth.getPrincipal();authenticator.requireRecent(user,(UUID)auth.getDetails());return user;
    }
    @GetMapping("/api/privacy/export")
    public ResponseEntity<Map<String,Object>> export(Authentication auth){
        long user=user(auth,authenticator);
        String name="Dhan-Folio-export-"+LocalDate.now(ZoneOffset.UTC)+".json";
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON)
                .header(HttpHeaders.CACHE_CONTROL,"no-store")
                .header(HttpHeaders.PRAGMA,"no-cache")
                .header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=\""+name+"\"")
                .header("X-Content-Type-Options","nosniff")
                .body(exports.export(user));
    }
    @PostMapping("/api/privacy/backup")
    public ResponseEntity<EncryptedBackupService.Envelope> backup(Authentication auth,@Valid @RequestBody Passphrase input){
        long user=user(auth,authenticator);
        String name="Dhan-Folio-backup-"+LocalDate.now(ZoneOffset.UTC)+".json";
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON)
                .header(HttpHeaders.CACHE_CONTROL,"no-store")
                .header(HttpHeaders.PRAGMA,"no-cache")
                .header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=\""+name+"\"")
                .header("X-Content-Type-Options","nosniff")
                .body(backups.create(user,input.passphrase()));
    }
    @PostMapping("/api/privacy/backup/preview")
    public ResponseEntity<EncryptedBackupService.Preview> preview(Authentication auth,@Valid @RequestBody PreviewInput input){
        long user=user(auth,authenticator);
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL,"no-store")
                .header(HttpHeaders.PRAGMA,"no-cache")
                .body(backups.preview(user,input.passphrase(),input.backup()));
    }
}
