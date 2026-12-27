package com.pennypilot.service;

import com.pennypilot.dto.*;
import com.pennypilot.entity.UpiCapture;
import com.pennypilot.entity.User;
import com.pennypilot.repository.TransactionRepository;
import com.pennypilot.repository.UpiCaptureRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

@Service
public class UpiCaptureService {
    private final UpiCaptureRepository captureRepository;
    private final TransactionRepository transactionRepository;
    private final EntityManager entityManager;

    public UpiCaptureService(UpiCaptureRepository captureRepository,
                             TransactionRepository transactionRepository,
                             EntityManager entityManager) {
        this.captureRepository = captureRepository;
        this.transactionRepository = transactionRepository;
        this.entityManager = entityManager;
    }

    public record CaptureResult(UpiCaptureResponse response, boolean created) {}

    /** Stores ONLY a notification observation; never moves money. */
    @Transactional
    public CaptureResult createCapture(Long userId, CreateUpiCaptureRequest request) {
        if (request == null || request.clientEventId() == null ||
                request.direction() == null || request.occurredAt() == null) {
            throw badRequest("Required capture fields are missing");
        }
        // Serialize capture and confirmation for this account owner.
        User user = entityManager.find(User.class, userId, LockModeType.PESSIMISTIC_WRITE);
        if (user == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "User not found");
        BigDecimal amount = validateAmount(request.amount());
        String source = normalizeSource(request.sourcePackage());
        String counterparty = trimToNull(request.counterparty(), 120);
        String reference = trimToNull(request.referenceId(), 80);
        if (reference != null) reference = reference.toUpperCase(Locale.ROOT);
        String eventId = request.clientEventId().toString();
        UpiCapture existing = captureRepository.findByUser_IdAndClientEventId(userId, eventId).orElse(null);
        if (existing != null) {
            if (!matchesExisting(existing, request, amount, source, counterparty, reference)) {
                throw conflict("Client event ID was already used with different details");
            }
            return new CaptureResult(toResponse(existing), false);
        }
        Instant now = Instant.now();
        if (request.occurredAt().truncatedTo(java.time.temporal.ChronoUnit.MICROS).isAfter(now.plus(Duration.ofMinutes(10))) ||
                request.occurredAt().truncatedTo(java.time.temporal.ChronoUnit.MICROS).isBefore(now.minus(Duration.ofDays(30)))) {
            throw badRequest("Event timestamp must be within the past 30 days");
        }

        UpiCapture capture = new UpiCapture();
        capture.setUser(user);
        capture.setClientEventId(eventId);
        capture.setDirection(request.direction());
        capture.setAmount(amount);
        capture.setCounterparty(counterparty);
        capture.setSourcePackage(source);
        capture.setReferenceId(reference);
        capture.setOccurredAt(request.occurredAt().truncatedTo(java.time.temporal.ChronoUnit.MICROS));

        Long duplicateId = findLikelyDuplicate(userId, capture);
        if (duplicateId != null || hasNearbyTransaction(userId, capture)) {
            capture.setStatus(UpiCaptureStatus.POSSIBLE_DUPLICATE);
            capture.setPossibleDuplicateOfCaptureId(duplicateId);
        } else {
            capture.setStatus(UpiCaptureStatus.PENDING_REVIEW);
        }
        UpiCapture saved = captureRepository.saveAndFlush(capture);
        return new CaptureResult(toResponse(saved), true);
    }

    /** A reference match is strongest; amount + direction + close event time is only a hint. */
    public Long findLikelyDuplicate(Long userId, UpiCapture capture) {
        if (capture.getReferenceId() != null) {
            List<UpiCapture> refs = captureRepository.findByUser_IdAndReferenceIdAndStatusNot(
                    userId, capture.getReferenceId(), UpiCaptureStatus.DISMISSED);
            Long referenceMatch = refs.stream()
                    .filter(c -> !Objects.equals(c.getId(), capture.getId()))
                    .min(Comparator.comparing(UpiCapture::getReceivedAt))
                    .map(UpiCapture::getId).orElse(null);
            if (referenceMatch != null) return referenceMatch;
        }
        Instant start = capture.getOccurredAt().minus(Duration.ofMinutes(5));
        Instant end = capture.getOccurredAt().plus(Duration.ofMinutes(5));
        return captureRepository.findByUser_IdAndDirectionAndAmountAndOccurredAtBetweenAndStatusNot(
                        userId, capture.getDirection(), capture.getAmount(), start, end, UpiCaptureStatus.DISMISSED)
                .stream().filter(c -> !Objects.equals(c.getId(), capture.getId()))
                .min(Comparator.comparing(UpiCapture::getReceivedAt))
                .map(UpiCapture::getId).orElse(null);
    }

    public boolean hasNearbyTransaction(Long userId, UpiCapture capture) {
        if (capture.getDirection() == UpiCaptureDirection.UNKNOWN) return false;
        var type = capture.getDirection() == UpiCaptureDirection.DEBIT
                ? com.pennypilot.entity.TransactionType.EXPENSE
                : com.pennypilot.entity.TransactionType.INCOME;
        return !transactionRepository.findByUser_IdAndTypeAndAmountAndOccurredAtBetween(
                userId, type, capture.getAmount(),
                capture.getOccurredAt().minus(Duration.ofMinutes(15)),
                capture.getOccurredAt().plus(Duration.ofMinutes(15))).isEmpty();
    }

    @Transactional(readOnly = true)
    public UpiCaptureResponse getCapture(Long userId, Long captureId) {
        return toResponse(captureRepository.findByIdAndUser_Id(captureId, userId).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Capture not found")));
    }

    @Transactional(readOnly = true)
    public UpiCapturePageResponse listCaptures(Long userId, UpiCaptureStatus status, int page, int size) {
        if (page < 0 || size < 1 || size > 100) throw badRequest("Invalid pagination");
        PageRequest pagination = PageRequest.of(page, size);
        Page<UpiCapture> result = status == null
                ? captureRepository.findByUser_IdOrderByReceivedAtDesc(userId, pagination)
                : captureRepository.findByUser_IdAndStatusOrderByReceivedAtDesc(userId, status, pagination);
        return new UpiCapturePageResponse(
                result.getContent().stream().map(this::toResponse).toList(),
                page, size, result.getTotalElements(), result.hasNext());
    }

    public UpiCaptureResponse toResponse(UpiCapture capture) {
        return new UpiCaptureResponse(
                capture.getId(), UUID.fromString(capture.getClientEventId()), capture.getDirection(),
                capture.getAmount(), capture.getCounterparty(), capture.getSourcePackage(),
                capture.getReferenceId(), capture.getOccurredAt(), capture.getReceivedAt(),
                capture.getStatus(), capture.getPossibleDuplicateOfCaptureId(),
                capture.getLinkedTransaction() == null ? null : capture.getLinkedTransaction().getId(),
                capture.getReviewedAt());
    }

    private boolean matchesExisting(UpiCapture existing, CreateUpiCaptureRequest request,
                                    BigDecimal amount, String source, String counterparty, String reference) {
        return existing.getDirection() == request.direction()
                && existing.getAmount().compareTo(amount) == 0
                && Objects.equals(existing.getSourcePackage(), source)
                && Objects.equals(existing.getCounterparty(), counterparty)
                && Objects.equals(existing.getReferenceId(), reference)
                && Objects.equals(existing.getOccurredAt(), request.occurredAt().truncatedTo(java.time.temporal.ChronoUnit.MICROS));
    }
    private BigDecimal validateAmount(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0 || amount.scale() > 2 ||
                amount.precision() - amount.scale() > 17) throw badRequest("Invalid capture amount");
        return amount.setScale(2, RoundingMode.UNNECESSARY);
    }
    private String normalizeSource(String value) {
        if (value == null || value.isBlank()) throw badRequest("Source package is required");
        String s = value.trim().toLowerCase(Locale.ROOT);
        if (s.length() > 180 || !s.matches("[a-z0-9_.]+")) throw badRequest("Invalid source package");
        return s;
    }
    private String trimToNull(String value, int max) {
        if (value == null) return null;
        String s = value.trim();
        if (s.length() > max) throw badRequest("Field too long");
        return s.isEmpty() ? null : s;
    }
    private ResponseStatusException badRequest(String msg) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, msg); }
    private ResponseStatusException conflict(String msg) { return new ResponseStatusException(HttpStatus.CONFLICT, msg); }
}
