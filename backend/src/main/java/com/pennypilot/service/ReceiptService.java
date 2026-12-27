package com.pennypilot.service;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Locale;

@Service
public class ReceiptService {
    public static final int MAX_BYTES = 2 * 1024 * 1024;
    private static final long MAX_PIXELS = 8_000_000;
    private final JdbcClient jdbc;

    public ReceiptService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public enum Target {
        TRANSACTION("transactions", "user_id", "transaction_id"),
        SHARED_EXPENSE("shared_expenses", "owner_id", "shared_expense_id"),
        UPI_CAPTURE("upi_captures", "user_id", "upi_capture_id");

        private final String table;
        private final String owner;
        private final String receiptKey;

        Target(String table, String owner, String receiptKey) {
            this.table = table;
            this.owner = owner;
            this.receiptKey = receiptKey;
        }
    }

    public record Receipt(String mediaType, byte[] image) {}

    @Transactional(readOnly = true)
    public Receipt get(long userId, Target target, long targetId) {
        return jdbc.sql("""
                        SELECT r.media_type, r.image FROM receipt_attachments r
                        JOIN %s t ON r.%s = t.id WHERE t.id = :id AND t.%s = :userId
                        """.formatted(target.table, target.receiptKey, target.owner))
                .param("id", targetId).param("userId", userId)
                .query((row, index) -> new Receipt(row.getString(1), row.getBytes(2)))
                .optional().orElseThrow(ReceiptService::notFound);
    }

    @Transactional
    public void put(long userId, Target target, long targetId, byte[] image) {
        String mediaType = validateImage(image);
        lockTarget(userId, target, targetId);
        jdbc.sql("""
                INSERT INTO receipt_attachments (%s, media_type, image)
                VALUES (:id, :type, :image) AS incoming
                ON DUPLICATE KEY UPDATE media_type = incoming.media_type, image = incoming.image
                """.formatted(target.receiptKey))
                .param("id", targetId).param("type", mediaType).param("image", image).update();
    }

    @Transactional
    public void remove(long userId, Target target, long targetId) {
        lockTarget(userId, target, targetId);
        jdbc.sql("DELETE FROM receipt_attachments WHERE " + target.receiptKey + " = :id")
                .param("id", targetId).update();
    }

    // Review holds the capture lock. Lock the transaction as well to serialize with receipt replacements.
    @Transactional
    public void moveFromCapture(long userId, long captureId, long transactionId) {
        lockTarget(userId, Target.TRANSACTION, transactionId);
        jdbc.sql("""
                UPDATE receipt_attachments source
                LEFT JOIN receipt_attachments existing ON existing.transaction_id = :transactionId
                SET source.transaction_id = :transactionId, source.upi_capture_id = NULL
                WHERE source.upi_capture_id = :captureId AND existing.id IS NULL
                """).param("captureId", captureId).param("transactionId", transactionId).update();
    }

    private void lockTarget(long userId, Target target, long targetId) {
        jdbc.sql("SELECT id FROM %s WHERE id = :id AND %s = :userId FOR UPDATE".formatted(target.table, target.owner))
                .param("id", targetId).param("userId", userId).query(Long.class).optional()
                .orElseThrow(ReceiptService::notFound);
    }

    private static String validateImage(byte[] image) {
        if (image.length > MAX_BYTES) throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE);
        try (var stream = new MemoryCacheImageInputStream(new ByteArrayInputStream(image))) {
            var readers = ImageIO.getImageReaders(stream);
            if (readers.hasNext()) {
                var reader = readers.next();
                try {
                    String format = reader.getFormatName().toLowerCase(Locale.ROOT);
                    reader.setInput(stream, true, true);
                    if ((format.equals("jpeg") || format.equals("png")) &&
                            (long) reader.getWidth(0) * reader.getHeight(0) <= MAX_PIXELS && reader.read(0) != null) {
                        return "image/" + format;
                    }
                } finally {
                    reader.dispose();
                }
            }
        } catch (IOException | IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid receipt image", ex);
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a JPEG or PNG receipt within the size limits");
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Receipt or receipt target not found");
    }
}
