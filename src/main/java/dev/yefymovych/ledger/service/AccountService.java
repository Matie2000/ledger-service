package dev.yefymovych.ledger.service;

import java.time.Clock;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.yefymovych.ledger.domain.Account;
import dev.yefymovych.ledger.error.BusinessRuleException;
import dev.yefymovych.ledger.error.NotFoundException;
import dev.yefymovych.ledger.repository.AccountRepository;

@Service
public class AccountService {

    private final AccountRepository accountRepository;
    private final Clock clock;

    public AccountService(AccountRepository accountRepository, Clock clock) {
        this.accountRepository = accountRepository;
        this.clock = clock;
    }

    @Transactional
    public Account create(String ownerName, String currency) {
        String name = ownerName.trim();
        if (Account.EXTERNAL_NAME.equalsIgnoreCase(name)) {
            throw new BusinessRuleException("RESERVED_NAME", "the owner name EXTERNAL is reserved");
        }
        // Every supported currency has an EXTERNAL account (seeded by Flyway); without one
        // deposits and withdrawals in that currency would be impossible.
        if (!accountRepository.existsBySystemAccountTrueAndCurrency(currency)) {
            throw new BusinessRuleException("UNSUPPORTED_CURRENCY", "currency " + currency + " is not supported");
        }
        return accountRepository.save(new Account(name, currency, clock.instant()));
    }

    @Transactional(readOnly = true)
    public Account get(Long id) {
        return accountRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("account " + id + " not found"));
    }
}
