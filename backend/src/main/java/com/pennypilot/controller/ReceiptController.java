package com.pennypilot.controller;

import com.pennypilot.service.ReceiptService;
import com.pennypilot.service.ReceiptService.Target;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;

@RestController
@RequestMapping("/api/receipts/{target}/{id}")
public class ReceiptController {
    private final ReceiptService receipts;

    public ReceiptController(ReceiptService receipts) {
        this.receipts = receipts;
    }

    @GetMapping
    public ResponseEntity<byte[]> view(@PathVariable Target target, @PathVariable long id, Authentication auth) {
        var receipt = receipts.get((Long) auth.getPrincipal(), target, id);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .contentType(MediaType.parseMediaType(receipt.mediaType())).body(receipt.image());
    }

    @PutMapping(consumes = {MediaType.IMAGE_JPEG_VALUE, MediaType.IMAGE_PNG_VALUE})
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void save(@PathVariable Target target, @PathVariable long id, Authentication auth,
                     HttpServletRequest request) throws IOException {
        if (request.getContentLengthLong() > ReceiptService.MAX_BYTES) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE);
        }
        receipts.put((Long) auth.getPrincipal(), target, id,
                request.getInputStream().readNBytes(ReceiptService.MAX_BYTES + 1));
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@PathVariable Target target, @PathVariable long id, Authentication auth) {
        receipts.remove((Long) auth.getPrincipal(), target, id);
    }
}
