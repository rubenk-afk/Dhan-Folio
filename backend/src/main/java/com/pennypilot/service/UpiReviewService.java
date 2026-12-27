package com.pennypilot.service;

import com.pennypilot.dto.*;
import com.pennypilot.entity.*;
import com.pennypilot.repository.*;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.*;

@Service
public class UpiReviewService {
    private static final List<UpiCaptureStatus> OPEN_STATES =
            List.of(UpiCaptureStatus.PENDING_REVIEW, UpiCaptureStatus.POSSIBLE_DUPLICATE);

    private final EntityManager entityManager;
    private final UpiCaptureRepository captureRepository;
    private final TransactionRepository transactionRepository;
    private final TransactionService transactionService;
    private final UpiCaptureService captureService;
    private final ReceiptService receipts;

    public UpiReviewService(EntityManager entityManager,
                            UpiCaptureRepository captureRepository,
                            TransactionRepository transactionRepository,
                            TransactionService transactionService,
                            UpiCaptureService captureService, ReceiptService receipts) {
        this.entityManager = entityManager;
        this.captureRepository = captureRepository;
        this.transactionRepository = transactionRepository;
        this.transactionService = transactionService;
        this.captureService = captureService;
        this.receipts = receipts;
    }

    /** A single review action, atomic with its optional personal transaction creation. */
    @Transactional
    public UpiCaptureResponse review(Long userId, UpiReviewRequest request) {
        lockUser(userId);
        return apply(userId, request);
    }

    /** All-or-nothing batch; a failed item rolls back every action and balance update. */
    @Transactional
    public UpiBatchReviewResponse reviewBatch(Long userId, UpiBatchReviewRequest request) {
        if (request == null || request.actions() == null || request.actions().isEmpty() ||
                request.actions().size() > 100) throw badRequest("Batch size must be 1 to 100");
        lockUser(userId);
        Set<Long> ids = new HashSet<>();
        for (UpiReviewRequest entry : request.actions()) {
            if (entry == null || entry.captureId() == null || !ids.add(entry.captureId())) {
                throw badRequest("Missing or repeated capture in batch");
            }
        }
        // Lock captures by ID to reduce lock inversion between concurrent batches.
        for (Long id : ids.stream().sorted().toList()) lockCapture(userId, id);
        List<UpiCaptureResponse> done = new ArrayList<>();
        for (UpiReviewRequest entry : request.actions()) done.add(apply(userId, entry));
        return new UpiBatchReviewResponse(done.size(), done);
    }

    private UpiCaptureResponse apply(Long userId, UpiReviewRequest request) {
        if (request == null || request.captureId() == null || request.action() == null) {
            throw badRequest("Review action and capture ID are required");
        }
        UpiCapture capture = lockCapture(userId, request.captureId());
        if (capture.getStatus() == UpiCaptureStatus.CONFIRMED ||
                capture.getStatus() == UpiCaptureStatus.DISMISSED) {
            // Repeated dismissals are harmless. Re-reviewing a confirmed capture
            // returns a conflict instead of silently accepting changed details.
            if (capture.getStatus() == UpiCaptureStatus.DISMISSED &&
                    request.action() == UpiReviewAction.DISMISS) {
                return captureService.toResponse(capture);
            }
            throw conflict("Capture was already reviewed; fetch its current state");
        }
        boolean corrected = request.correctedAmount() != null || request.correctedDirection() != null ||
                request.correctedCounterparty() != null;
        if (corrected && request.action() != UpiReviewAction.CONFIRM) {
            throw badRequest("Corrections require recording a reviewed transaction");
        }
        if (request.action() == UpiReviewAction.DISMISS) {
            if (request.accountId() != null || request.existingTransactionId() != null) {
                throw badRequest("Dismiss does not accept account or transaction IDs");
            }
            capture.setStatus(UpiCaptureStatus.DISMISSED);
            capture.setReviewedAt(Instant.now());
            return captureService.toResponse(capture);
        }
        var direction = request.correctedDirection() == null ? capture.getDirection() : request.correctedDirection();
        if (direction == UpiCaptureDirection.UNKNOWN) {
            throw conflict("Choose the verified payment direction before recording");
        }
        TransactionType type = direction == UpiCaptureDirection.DEBIT ? TransactionType.EXPENSE : TransactionType.INCOME;
        var amount = request.correctedAmount() == null ? capture.getAmount() : request.correctedAmount();

        // A bank reference is a strong duplicate signal. Never confirm it twice.
        boolean referenceAlreadyConfirmed = capture.getReferenceId() != null &&
                captureRepository.findByUser_IdAndReferenceIdAndStatusNot(
                        userId, capture.getReferenceId(), UpiCaptureStatus.DISMISSED)
                        .stream().anyMatch(c -> !Objects.equals(c.getId(), capture.getId()) &&
                                c.getStatus() == UpiCaptureStatus.CONFIRMED);
        if (referenceAlreadyConfirmed) throw conflict("Reference already belongs to a confirmed capture");

        if (request.action() == UpiReviewAction.LINK_EXISTING) {
            if (request.existingTransactionId() == null || request.accountId() != null ||
                    request.categoryId() != null) {
                throw badRequest("LINK_EXISTING needs only an existing transaction ID");
            }
            Transaction txn = transactionRepository.findByIdAndUser_Id(
                    request.existingTransactionId(), userId).orElseThrow(() ->
                    new ResponseStatusException(HttpStatus.NOT_FOUND, "Transaction not found"));
            if (txn.getType() != type || txn.getAmount().compareTo(capture.getAmount()) != 0) {
                throw conflict("Existing transaction type and amount must match the capture");
            }
            if (captureRepository.existsByLinkedTransaction_Id(txn.getId())) {
                throw conflict("This transaction is already linked to another UPI capture");
            }
            capture.setLinkedTransaction(txn);
            txn.setPaymentSource("UPI");
        } else if (request.action() == UpiReviewAction.CONFIRM) {
            if (request.accountId() == null || request.existingTransactionId() != null) {
                throw badRequest("CONFIRM requires an account ID and no existing transaction ID");
            }
            boolean suspect = capture.getStatus() == UpiCaptureStatus.POSSIBLE_DUPLICATE ||
                    captureService.findLikelyDuplicate(userId, capture) != null ||
                    captureService.hasNearbyTransaction(userId, capture);
            if (amount.compareTo(capture.getAmount()) != 0 || direction != capture.getDirection()) {
                var at = capture.getOccurredAt();
                suspect |= !transactionRepository.findByUser_IdAndTypeAndAmountAndOccurredAtBetween(
                        userId, type, amount, at.minus(Duration.ofMinutes(5)), at.plus(Duration.ofMinutes(5))).isEmpty();
                suspect |= captureRepository.findByUser_IdAndDirectionAndAmountAndOccurredAtBetweenAndStatusNot(
                                userId, direction, amount, at.minus(Duration.ofMinutes(5)), at.plus(Duration.ofMinutes(5)), UpiCaptureStatus.DISMISSED)
                        .stream().anyMatch(item -> !Objects.equals(item.getId(), capture.getId()));
            }
            if (suspect && !request.allowPotentialDuplicate()) {
                throw conflict("Possible duplicate: review the matches or explicitly allow it");
            }
            // Reuse the only service that updates balances, categories and ownership.
            CreateTransactionRequest input = new CreateTransactionRequest();
            input.setType(type);
            input.setAmount(amount);
            String description = request.description() == null || request.description().isBlank()
                    ? "UPI " + (type == TransactionType.EXPENSE ? "payment" : "receipt")
                    : request.description().trim();
            if (description.length() > 255) throw badRequest("Description too long");
            input.setDescription(description);
            input.setOccurredAt(capture.getOccurredAt());
            input.setMerchant(request.correctedCounterparty() == null ? capture.getCounterparty() : request.correctedCounterparty());
            input.setCategoryId(request.categoryId());
            if (type == TransactionType.EXPENSE) input.setSourceAccountId(request.accountId());
            else input.setDestinationAccountId(request.accountId());
            Long txnId = transactionService.recordUpiTransaction(userId, input);
            capture.setLinkedTransaction(entityManager.getReference(Transaction.class, txnId));
        } else {
            throw badRequest("Unsupported review action");
        }
        capture.setStatus(UpiCaptureStatus.CONFIRMED);
        capture.setReviewedAt(Instant.now());
        // Flush all changes in the same transaction. Failure rolls back account changes.
        captureRepository.flush();
        receipts.moveFromCapture(userId, capture.getId(), capture.getLinkedTransaction().getId());
        return captureService.toResponse(capture);
    }

    @Transactional(readOnly = true)
    public UpiReviewSummaryResponse summary(Long userId, int remindAfterMinutes) {
        if (remindAfterMinutes < 1 || remindAfterMinutes > 10080) {
            throw badRequest("remindAfterMinutes must be between 1 and 10080");
        }
        Instant now = Instant.now();
        Instant oldest = captureRepository.findFirstByUser_IdAndStatusInOrderByReceivedAtAsc(
                userId, OPEN_STATES).map(UpiCapture::getReceivedAt).orElse(null);
        return new UpiReviewSummaryResponse(
                captureRepository.countByUser_IdAndStatus(userId, UpiCaptureStatus.PENDING_REVIEW),
                captureRepository.countByUser_IdAndStatus(userId, UpiCaptureStatus.POSSIBLE_DUPLICATE),
                captureRepository.countByUser_IdAndStatusInAndReceivedAtBefore(
                        userId, OPEN_STATES, now.minus(Duration.ofMinutes(remindAfterMinutes))),
                oldest, now);
    }

    @Transactional(readOnly = true)
    public List<UpiMatchSuggestion> suggestions(Long userId, Long captureId) {
        UpiCapture capture = captureRepository.findByIdAndUser_Id(captureId, userId).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Capture not found"));
        if (capture.getDirection() == UpiCaptureDirection.UNKNOWN) return List.of();
        TransactionType type = capture.getDirection() == UpiCaptureDirection.DEBIT
                ? TransactionType.EXPENSE : TransactionType.INCOME;
        return transactionRepository.findByUser_IdAndTypeAndAmountAndOccurredAtBetween(
                        userId, type, capture.getAmount(),
                        capture.getOccurredAt().minus(Duration.ofDays(2)),
                        capture.getOccurredAt().plus(Duration.ofDays(2)))
                .stream().filter(t -> !captureRepository.existsByLinkedTransaction_Id(t.getId()))
                .limit(20).map(t -> new UpiMatchSuggestion(t.getId(), t.getAmount(),
                        t.getType().name(), t.getDescription(), t.getOccurredAt())).toList();
    }

    private void lockUser(Long userId) {
        if (entityManager.find(User.class, userId, LockModeType.PESSIMISTIC_WRITE) == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "User not found");
        }
    }
    private UpiCapture lockCapture(Long userId, Long captureId) {
        UpiCapture capture = entityManager.find(UpiCapture.class, captureId, LockModeType.PESSIMISTIC_WRITE);
        if (capture == null || !capture.getUser().getId().equals(userId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Capture not found");
        }
        return capture;
    }
    private ResponseStatusException badRequest(String msg) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, msg); }
    private ResponseStatusException conflict(String msg) { return new ResponseStatusException(HttpStatus.CONFLICT, msg); }
}
