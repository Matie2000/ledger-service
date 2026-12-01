package dev.yefymovych.ledger.service;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.yefymovych.ledger.domain.LedgerEntry;
import dev.yefymovych.ledger.error.NotFoundException;
import dev.yefymovych.ledger.repository.AccountRepository;
import dev.yefymovych.ledger.repository.LedgerEntryRepository;

@Service
public class StatementService {

    private final AccountRepository accountRepository;
    private final LedgerEntryRepository ledgerEntryRepository;

    public StatementService(AccountRepository accountRepository, LedgerEntryRepository ledgerEntryRepository) {
        this.accountRepository = accountRepository;
        this.ledgerEntryRepository = ledgerEntryRepository;
    }

    /**
     * Newest first. Sorting by id (not by timestamp) gives a stable order even when two
     * entries share the same instant, and matches the (account_id, id DESC) index.
     */
    @Transactional(readOnly = true)
    public Page<LedgerEntry> statement(Long accountId, int page, int size) {
        if (!accountRepository.existsById(accountId)) {
            throw new NotFoundException("account " + accountId + " not found");
        }
        return ledgerEntryRepository.findByAccountId(accountId,
                PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "id")));
    }
}
