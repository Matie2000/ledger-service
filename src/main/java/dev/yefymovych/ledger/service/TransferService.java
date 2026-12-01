package dev.yefymovych.ledger.service;

import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import dev.yefymovych.ledger.domain.Account;
import dev.yefymovych.ledger.domain.EntryDirection;
import dev.yefymovych.ledger.domain.LedgerEntry;
import dev.yefymovych.ledger.domain.Transfer;
import dev.yefymovych.ledger.error.CurrencyMismatchException;
import dev.yefymovych.ledger.error.IdempotencyConflictException;
import dev.yefymovych.ledger.error.NotFoundException;
import dev.yefymovych.ledger.error.SameAccountException;
import dev.yefymovych.ledger.repository.AccountRepository;
import dev.yefymovych.ledger.repository.LedgerEntryRepository;
import dev.yefymovych.ledger.repository.TransferRepository;

/**
 * The heart of the ledger. A transfer is: lock both accounts, check the rules, move the
 * balances and write the two ledger entries, all in one database transaction.
 *
 * <p>This class is deliberately not @Transactional itself. The money-moving part runs in an
 * explicit TransactionTemplate so that a lost idempotency race (unique constraint violation,
 * which aborts that transaction) can be caught here, outside the transaction, and turned
 * into "return the winner's transfer".
 */
@Service
public class TransferService {

    private final AccountRepository accountRepository;
    private final TransferRepository transferRepository;
    private final LedgerEntryRepository ledgerEntryRepository;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    public TransferService(AccountRepository accountRepository, TransferRepository transferRepository,
                           LedgerEntryRepository ledgerEntryRepository,
                           PlatformTransactionManager transactionManager, Clock clock) {
        this.accountRepository = accountRepository;
        this.transferRepository = transferRepository;
        this.ledgerEntryRepository = ledgerEntryRepository;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    /** Deposit = transfer from the EXTERNAL account of the currency into the account. */
    public TransferResult deposit(Long accountId, TransferCommandInput input, String idempotencyKey) {
        Account account = findAccount(accountId);
        Account external = findExternal(account.getCurrency());
        String description = input.description() == null ? "Deposit" : input.description();
        TransferCommand command = new TransferCommand(external.getId(), account.getId(),
                input.amount(), account.getCurrency(), description);
        return execute(idempotencyKey, command);
    }

    /** Withdrawal = transfer from the account to the EXTERNAL account of the currency. */
    public TransferResult withdraw(Long accountId, TransferCommandInput input, String idempotencyKey) {
        Account account = findAccount(accountId);
        Account external = findExternal(account.getCurrency());
        String description = input.description() == null ? "Withdrawal" : input.description();
        TransferCommand command = new TransferCommand(account.getId(), external.getId(),
                input.amount(), account.getCurrency(), description);
        return execute(idempotencyKey, command);
    }

    /**
     * Idempotent transfer. The same key + same request returns the original transfer,
     * the same key + a different request is a conflict.
     */
    public TransferResult execute(String idempotencyKey, TransferCommand command) {
        // Fast path: a plain retry of a request that already completed.
        Optional<Transfer> existing = transferRepository.findByIdempotencyKey(idempotencyKey);
        if (existing.isPresent()) {
            return replay(existing.get(), command, idempotencyKey);
        }
        try {
            return transactionTemplate.execute(status -> transferInTransaction(idempotencyKey, command));
        } catch (DataIntegrityViolationException e) {
            // Two requests with the same key raced past the checks above and the UNIQUE
            // constraint on idempotency_key rejected the loser. The winner is committed by
            // now, so return its transfer. If no transfer with this key exists, the violation
            // was something else and must not be hidden.
            Transfer winner = transferRepository.findByIdempotencyKey(idempotencyKey).orElseThrow(() -> e);
            return replay(winner, command, idempotencyKey);
        }
    }

    @Transactional(readOnly = true)
    public Transfer get(Long id) {
        return transferRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("transfer " + id + " not found"));
    }

    private TransferResult transferInTransaction(String idempotencyKey, TransferCommand command) {
        if (command.fromAccountId().equals(command.toAccountId())) {
            throw new SameAccountException();
        }
        Map<Long, Account> locked = lockAccountsInOrder(command);

        // Re-check the key now that we hold the locks. A request with the same key that was
        // waiting for these locks must see the winner's transfer here, otherwise it could
        // fail with "insufficient funds" on a balance the winner already spent.
        Optional<Transfer> winner = transferRepository.findByIdempotencyKey(idempotencyKey);
        if (winner.isPresent()) {
            return replay(winner.get(), command, idempotencyKey);
        }

        Account from = locked.get(command.fromAccountId());
        Account to = locked.get(command.toAccountId());
        if (!from.getCurrency().equals(command.currency()) || !to.getCurrency().equals(command.currency())) {
            throw new CurrencyMismatchException("both accounts must use the transfer currency "
                    + command.currency() + " (from: " + from.getCurrency() + ", to: " + to.getCurrency() + ")");
        }

        from.debit(command.amount());   // throws InsufficientFundsException for a normal account
        to.credit(command.amount());

        var now = clock.instant();
        Transfer transfer = transferRepository.saveAndFlush(new Transfer(from.getId(), to.getId(),
                command.amount(), command.currency(), command.description(), idempotencyKey, now));
        ledgerEntryRepository.saveAll(List.of(
                new LedgerEntry(transfer.getId(), from.getId(), to.getId(), EntryDirection.DEBIT, command.amount(), now),
                new LedgerEntry(transfer.getId(), to.getId(), from.getId(), EntryDirection.CREDIT, command.amount(), now)));
        return new TransferResult(transfer, true);
    }

    /**
     * Locks both rows with SELECT ... FOR UPDATE, always the lower account id first, so two
     * opposite transfers (A to B and B to A) can never wait for each other in a cycle.
     *
     * <p>Alternative not chosen: optimistic locking (@Version) with retry. It performs well when
     * conflicts are rare, but accounts like EXTERNAL are hot rows: many transfers would fail at
     * commit and retry, and the retry logic itself must be made idempotent and bounded.
     * Pessimistic locks make hot-row contention a simple queue and the invariant easy to explain.
     */
    private Map<Long, Account> lockAccountsInOrder(TransferCommand command) {
        Map<Long, Account> locked = new HashMap<>();
        for (Long id : LockOrdering.ascending(command.fromAccountId(), command.toAccountId())) {
            Account account = accountRepository.findByIdForUpdate(id)
                    .orElseThrow(() -> new NotFoundException("account " + id + " not found"));
            locked.put(id, account);
        }
        return locked;
    }

    private TransferResult replay(Transfer stored, TransferCommand command, String idempotencyKey) {
        if (!command.describes(stored)) {
            throw new IdempotencyConflictException(idempotencyKey);
        }
        return new TransferResult(stored, false);
    }

    private Account findAccount(Long id) {
        return accountRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("account " + id + " not found"));
    }

    private Account findExternal(String currency) {
        return accountRepository.findBySystemAccountTrueAndCurrency(currency)
                .orElseThrow(() -> new IllegalStateException("no EXTERNAL account for " + currency));
    }
}
