package com.pennypilot.controller;

import com.pennypilot.security.AuthenticatorService;
import com.pennypilot.service.PrivacyExportService;
import com.pennypilot.service.EncryptedBackupService;
import com.pennypilot.service.BackupRestoreService;
import com.pennypilot.service.AccountDeletionService;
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
    private final BackupRestoreService restores;
    private final AccountDeletionService deletions;
    public PrivacyController(AuthenticatorService authenticator,PrivacyExportService exports,EncryptedBackupService backups,
                             BackupRestoreService restores,AccountDeletionService deletions){
        this.authenticator=authenticator;this.exports=exports;this.backups=backups;this.restores=restores;this.deletions=deletions;
    }
    record Passphrase(@NotBlank String passphrase){}
    record PreviewInput(@NotBlank String passphrase,EncryptedBackupService.Envelope backup){}
    record RestoreInput(@NotBlank String passphrase,EncryptedBackupService.Envelope backup,
                        @NotBlank String restoreToken,@NotBlank String confirmation){}
    record DeleteInput(@NotBlank String previewToken,@NotBlank String confirmation){}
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
    public ResponseEntity<BackupRestoreService.Preview> preview(Authentication auth,@Valid @RequestBody PreviewInput input){
        long user=user(auth,authenticator);
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL,"no-store")
                .header(HttpHeaders.PRAGMA,"no-cache")
                .body(restores.preview(user,(UUID)auth.getDetails(),input.passphrase(),input.backup()));
    }
    @PostMapping("/api/privacy/backup/restore")
    public ResponseEntity<BackupRestoreService.Result> restore(Authentication auth,@Valid @RequestBody RestoreInput input){
        long user=user(auth,authenticator);
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL,"no-store")
                .header(HttpHeaders.PRAGMA,"no-cache")
                .body(restores.restore(user,(UUID)auth.getDetails(),input.passphrase(),input.backup(),input.restoreToken(),input.confirmation()));
    }
    @PostMapping("/api/privacy/deletion/preview")
    public ResponseEntity<AccountDeletionService.Preview> deletionPreview(Authentication auth){
        long user=user(auth,authenticator);
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL,"no-store")
                .header(HttpHeaders.PRAGMA,"no-cache")
                .body(deletions.preview(user,(UUID)auth.getDetails()));
    }
    @PostMapping("/api/privacy/deletion/confirm")
    public ResponseEntity<Void> delete(Authentication auth,@Valid @RequestBody DeleteInput input){
        long user=user(auth,authenticator);
        deletions.delete(user,(UUID)auth.getDetails(),input.previewToken(),input.confirmation());
        return ResponseEntity.noContent().header(HttpHeaders.CACHE_CONTROL,"no-store").build();
    }
}
