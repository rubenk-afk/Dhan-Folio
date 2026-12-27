
package com.pennypilot.service;

import com.pennypilot.dto.CreateTransactionRequest;
import com.pennypilot.dto.TransactionResponse;

import com.pennypilot.entity.Account;
import com.pennypilot.entity.AccountType;
import com.pennypilot.entity.Category;
import com.pennypilot.entity.Transaction;
import com.pennypilot.entity.TransactionType;
import com.pennypilot.entity.User;

import com.pennypilot.repository.CategoryRepository;
import com.pennypilot.repository.TransactionRepository;
import com.pennypilot.repository.UserRepository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import com.pennypilot.dto.UpdateTransactionRequest;
import com.pennypilot.dto.UpdateTransactionCategoryRequest;

@Service
public class TransactionService {

    private final TransactionRepository transactionRepository;
    private final UserRepository userRepository;
    private final CategoryRepository categoryRepository;
    private final EntityManager entityManager;

    public TransactionService(
            TransactionRepository transactionRepository,
            UserRepository userRepository,
            EntityManager entityManager,
            CategoryRepository categoryRepository) {

        this.transactionRepository = transactionRepository;
        this.userRepository = userRepository;
        this.entityManager = entityManager;
        this.categoryRepository = categoryRepository;
    }

    // CREATE TRANSACTION
    @Transactional
    public Long createTransaction(
            Long userId,
            CreateTransactionRequest request) {
        return create(userId, request, "MANUAL");
    }

    @Transactional
    public Long recordUpiTransaction(Long userId, CreateTransactionRequest request) {
        return create(userId, request, "UPI");
    }

    private Long create(Long userId, CreateTransactionRequest request, String paymentSource) {
        User user = entityManager.find(User.class, userId, LockModeType.PESSIMISTIC_WRITE);
        if (user == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "User not found");

        BigDecimal amount = request.getAmount();

        if (request.getType() == null ||
                amount == null ||
                amount.signum() <= 0 ||
                amount.scale() > 2 ||
                amount.precision() - amount.scale() > 17) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid transaction type or amount"
            );
        }

        String description = request.getDescription() == null ? null : request.getDescription().trim();
        if (description != null && description.length() > 255) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Description too long");
        }
        var occurredAt = validatedDate(request.getOccurredAt());
        String merchant = optionalText(request.getMerchant(), 120);
        String note = optionalText(request.getNote(), 500);
        String requestKey = request.getClientRequestId() == null ? null : request.getClientRequestId().toString();
        String fingerprint = com.pennypilot.util.RequestFingerprint.of(request.getType(), amount.setScale(2),
                description, request.getSourceAccountId(), request.getDestinationAccountId(), request.getCategoryId());
        // Preserve idempotency for request IDs created before metadata was supported.
        if (occurredAt != null || merchant != null || note != null) {
            fingerprint = com.pennypilot.util.RequestFingerprint.of(fingerprint, occurredAt, merchant, note);
        }
        if (requestKey != null) {
            Transaction existing = transactionRepository.findByUser_IdAndClientRequestId(userId, requestKey).orElse(null);
            if (existing != null) {
                if (!java.util.Objects.equals(existing.getRequestFingerprint(), fingerprint)) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "Request ID already used with different details");
                }
                return existing.getId();
            }
        }

        // CATEGORY VALIDATION
        Category category = null;
        Long categoryId = request.getCategoryId();

        if (request.getType() == TransactionType.TRANSFER
                && categoryId != null) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Transfers cannot have categories"
            );
        }

        if (categoryId != null) {

            category = categoryRepository
                    .findByIdAndUser_Id(categoryId, userId)
                    .orElseThrow(() ->
                            new ResponseStatusException(
                                    HttpStatus.NOT_FOUND,
                                    "Category not found"
                            )
                    );

            if (category.isArchived()) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Archived categories cannot be used"
                );
            }

            if (category.getType() != request.getType()) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Category type does not match transaction type"
                );
            }
        }

        // ACCOUNT VALIDATION
        Account source = null;
        Account destination = null;

        Long sourceId = request.getSourceAccountId();
        Long destinationId = request.getDestinationAccountId();

        switch (request.getType()) {

            case INCOME -> {

                if (destinationId == null || sourceId != null) {
                    throw new ResponseStatusException(
                            HttpStatus.BAD_REQUEST,
                            "Income requires only a destination account"
                    );
                }

                destination = lockAccount(destinationId, userId);

                destination.setBalance(
                        checkedBalance(destination.getBalance().add(amount))
                );
            }

            case EXPENSE -> {

                if (sourceId == null || destinationId != null) {
                    throw new ResponseStatusException(
                            HttpStatus.BAD_REQUEST,
                            "Expense requires only a source account"
                    );
                }

                source = lockAccount(sourceId, userId);

                deductBalance(source, amount);
            }

            case TRANSFER -> {

                if (sourceId == null ||
                        destinationId == null ||
                        sourceId.equals(destinationId)) {

                    throw new ResponseStatusException(
                            HttpStatus.BAD_REQUEST,
                            "Transfer requires two different accounts"
                    );
                }

                // Lock both accounts in consistent ID order
                Account first = lockAccount(
                        Math.min(sourceId, destinationId),
                        userId
                );

                Account second = lockAccount(
                        Math.max(sourceId, destinationId),
                        userId
                );

                if (sourceId < destinationId) {
                    source = first;
                    destination = second;
                } else {
                    source = second;
                    destination = first;
                }

                deductBalance(source, amount);

                destination.setBalance(
                        checkedBalance(destination.getBalance().add(amount))
                );
            }
        }

        // SAVE TRANSACTION
        Transaction transaction = new Transaction();

        transaction.setUser(user);
        transaction.setClientRequestId(requestKey);
        transaction.setRequestFingerprint(requestKey == null ? null : fingerprint);
        transaction.setType(request.getType());
        transaction.setAmount(amount);

        transaction.setDescription(
                request.getDescription() == null
                        ? null
                        : request.getDescription().trim()
        );

        transaction.setSourceAccount(source);
        transaction.setDestinationAccount(destination);
        transaction.setCategory(category);
        if (occurredAt != null) transaction.setOccurredAt(occurredAt);
        transaction.setMerchant(merchant);
        transaction.setNote(note);
        transaction.setPaymentSource(paymentSource);

        Transaction saved =
                transactionRepository.save(transaction);

        return saved.getId();
    }

    // GET USER TRANSACTION HISTORY
    @Transactional(readOnly = true)
    public List<TransactionResponse> getUserTransactions(
            Long userId) {

        List<Transaction> transactions =
                transactionRepository
                        .findByUser_IdOrderByOccurredAtDescIdDesc(userId);

        return transactions.stream().map(this::toResponse).toList();
    }

    // LOCK AND VALIDATE ACCOUNT
    private Account lockAccount(
            Long accountId,
            Long userId) {

        Account account = entityManager.find(
                Account.class,
                accountId,
                LockModeType.PESSIMISTIC_WRITE
        );

        if (account == null ||
                !account.getUser().getId().equals(userId)) {

            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Account not found"
            );
        }

        if (account.isArchived()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Archived accounts cannot be used"
            );
        }

        if (account.getType() == AccountType.CREDIT_CARD) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Credit card transactions are not supported yet"
            );
        }

        return account;
    }

    private BigDecimal checkedBalance(BigDecimal value) {
        if (value.compareTo(new BigDecimal("99999999999999999.99")) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Account balance limit exceeded");
        }
        return value;
    }

    // DEDUCT MONEY SAFELY
    private void deductBalance(
            Account account,
            BigDecimal amount) {

        if (account.getBalance().compareTo(amount) < 0) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Insufficient account balance"
            );
        }

        account.setBalance(
                account.getBalance().subtract(amount)
        );
    }

    @Transactional(readOnly = true)
    public TransactionResponse getTransactionById(
            Long userId,
            Long transactionId) {

        // STEP 1: Find transaction belonging to user
        Transaction transaction = transactionRepository
                .findByIdAndUser_Id(transactionId, userId)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Transaction not found"
                        )
                );

        return toResponse(transaction);
    }

    private TransactionResponse toResponse(Transaction transaction) {
        return new TransactionResponse(
                transaction.getId(),
                transaction.getType(),
                transaction.getAmount(),
                transaction.getDescription(),

                transaction.getSourceAccount() == null
                        ? null
                        : transaction.getSourceAccount().getId(),

                transaction.getDestinationAccount() == null
                        ? null
                        : transaction.getDestinationAccount().getId(),

                transaction.getCreatedAt(),

                transaction.getCategory() == null
                        ? null
                        : transaction.getCategory().getId(),
                transaction.getOccurredAt(), transaction.getMerchant(), transaction.getNote(), transaction.getPaymentSource()
        );
    }

    @Transactional
    public void updateTransaction(
            Long userId,
            Long transactionId,
            UpdateTransactionRequest request) {

        // STEP 1: Find transaction belonging to user
        Transaction transaction = transactionRepository
                .findByIdAndUser_Id(transactionId, userId)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Transaction not found"
                        )
                );

        // STEP 2: Validate description
        String description = request.getDescription();

        if (description == null ||
                description.isBlank() ||
                description.length() > 255) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Description must be between 1 and 255 characters"
            );
        }

        // STEP 3: Update description
        transaction.setDescription(description.trim());
        if (request.getOccurredAt() != null) transaction.setOccurredAt(validatedDate(request.getOccurredAt()));
        if (request.getMerchant() != null) transaction.setMerchant(optionalText(request.getMerchant(), 120));
        if (request.getNote() != null) transaction.setNote(optionalText(request.getNote(), 500));
    }

    private java.time.Instant validatedDate(java.time.Instant date) {
        if (date != null && (date.isBefore(java.time.Instant.parse("1900-01-01T00:00:00Z")) ||
                date.isAfter(java.time.Instant.now().plusSeconds(600)))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a transaction date and time in the past");
        }
        return date == null ? null : date.truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    }

    private String optionalText(String text, int length) {
        if (text == null || text.isBlank()) return null;
        String trimmed = text.trim();
        if (trimmed.length() > length) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Transaction text is too long");
        return trimmed;
    }

    @Transactional
    public void updateTransactionCategory(
            Long userId,
            Long transactionId,
            UpdateTransactionCategoryRequest request) {

        // STEP 1: Find the user's transaction
        Transaction transaction = transactionRepository
                .findByIdAndUser_Id(transactionId, userId)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Transaction not found"
                        )
                );

        // STEP 2: Transfers cannot have categories
        if (transaction.getType() == TransactionType.TRANSFER) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Transfers cannot have categories"
            );
        }

        // STEP 3: Find the selected category
        Long categoryId = request.getCategoryId();

        if (categoryId == null || categoryId <= 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Valid category ID is required"
            );
        }

        Category category = categoryRepository
                .findByIdAndUser_Id(categoryId, userId)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Category not found"
                        )
                );

        // STEP 4: Reject archived categories
        if (category.isArchived()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Archived categories cannot be used"
            );
        }

        // STEP 5: Validate category type
        if (category.getType() != transaction.getType()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Category type does not match transaction type"
            );
        }

        // STEP 6: Update category
        transaction.setCategory(category);
    }

    @Transactional
    public void removeTransactionCategory(
            Long userId,
            Long transactionId) {

        Transaction transaction = transactionRepository
                .findByIdAndUser_Id(transactionId, userId)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Transaction not found"
                        )
                );

        if (transaction.getType() == TransactionType.TRANSFER) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Transfers do not have categories"
            );
        }

        transaction.setCategory(null);
    }

}
