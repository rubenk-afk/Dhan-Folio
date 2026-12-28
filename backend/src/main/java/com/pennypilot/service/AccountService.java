
package com.pennypilot.service;

import com.pennypilot.dto.CreateAccountRequest;
import com.pennypilot.entity.Account;
import com.pennypilot.entity.User;
import com.pennypilot.repository.AccountRepository;
import com.pennypilot.repository.UserRepository;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.pennypilot.dto.AccountResponse;
import java.util.List;
import com.pennypilot.dto.UpdateAccountRequest;
import com.pennypilot.entity.AccountType;



@Service
@org.springframework.transaction.annotation.Transactional
public class AccountService {

    private final AccountRepository accountRepository;
    private final UserRepository userRepository;

    public AccountService(
            AccountRepository accountRepository,
            UserRepository userRepository) {

        this.accountRepository = accountRepository;
        this.userRepository = userRepository;
    }

    public Long createAccount(
            Long userId,
            CreateAccountRequest request) {

        User user = userRepository.findById(userId)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.UNAUTHORIZED,
                                "Authenticated user not found"
                        )
                );

        Account account = new Account();

        account.setName(request.getName().trim());
        account.setType(request.getType());
        String currency=request.getCurrency()==null?user.getLedgerCurrency():request.getCurrency();
        if(!java.util.Set.of("INR","USD","EUR","GBP","AED").contains(currency))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Unsupported account currency");
        account.setCurrency(currency);
        account.setBalance(request.getInitialBalance());
        account.setOpeningBalance(request.getInitialBalance());
        account.setProvider(normalizeProvider(request.getProvider()));
        account.setCreatedAt(java.time.Instant.now());
        account.setUser(user);

        Account savedAccount = accountRepository.save(account);

        return savedAccount.getId();
    }

    public List<AccountResponse> getUserAccounts(Long userId) {

        List<Account> accounts =
                accountRepository.findByUser_IdAndArchivedFalse(userId);

        return accounts.stream().map(this::response).toList();
    }

    public List<AccountResponse> getArchivedAccounts(Long userId) {
        return accountRepository.findByUser_IdAndArchivedTrue(userId).stream().map(this::response).toList();
    }

    private AccountResponse response(Account account) {
        return new AccountResponse(account.getId(), account.getName(), account.getType(), account.getCurrency(), account.getBalance(),
                account.getProvider(), account.getOpeningBalance(), account.getCreatedAt(), account.isArchived());
    }

    public void archiveAccount(Long userId, Long accountId) {

        Account account = accountRepository
                .findByIdAndUser_Id(accountId, userId)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Account not found"
                        )
                );

        if (account.isArchived()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Account is already archived"
            );
        }

        if (account.getBalance().signum() != 0) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Clear the remaining balance before archiving"
            );
        }

        account.setArchived(true);

        accountRepository.save(account);
    }

    public void restoreAccount(Long userId, Long accountId) {

        Account account = accountRepository
                .findByIdAndUser_Id(accountId, userId)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Account not found"
                        )
                );

        if (!account.isArchived()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Account is already active"
            );
        }

        account.setArchived(false);

        accountRepository.save(account);
    }

    public void updateAccount(
            Long userId,
            Long accountId,
            UpdateAccountRequest request) {

        Account account = accountRepository
                .findByIdAndUser_Id(accountId, userId)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Account not found"
                        )
                );

        if (account.isArchived()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Archived accounts cannot be edited"
            );
        }

        if (request.getName() == null &&
                request.getType() == null && request.getProvider() == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Provide a name, account type or provider"
            );
        }

        if (request.getType() != null &&
                request.getType() != account.getType()) {

            if (request.getType() == AccountType.CREDIT_CARD ||
                    account.getType() == AccountType.CREDIT_CARD) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Credit card type changes are not supported yet"
                );
            }

            if (account.getBalance().signum() != 0) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Clear the balance before changing account type"
                );
            }
        }

        if (request.getName() != null) {
            String name = request.getName().trim();

            if (name.isBlank()) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Account name cannot be blank"
                );
            }

            account.setName(name);
        }

        if (request.getType() != null) {
            account.setType(request.getType());
        }

        if (request.getProvider() != null) account.setProvider(normalizeProvider(request.getProvider()));
        accountRepository.save(account);
    }

    private String normalizeProvider(String provider) {
        return provider == null || provider.isBlank() ? null : provider.trim();
    }
}
