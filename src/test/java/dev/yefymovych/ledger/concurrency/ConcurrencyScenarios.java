package dev.yefymovych.ledger.concurrency;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import dev.yefymovych.ledger.domain.Account;
import dev.yefymovych.ledger.error.IdempotencyConflictException;
import dev.yefymovych.ledger.error.InsufficientFundsException;
import dev.yefymovych.ledger.repository.LedgerEntryRepository;
import dev.yefymovych.ledger.repository.TransferRepository;
import dev.yefymovych.ledger.service.AccountService;
import dev.yefymovych.ledger.service.AuditService;
import dev.yefymovych.ledger.service.TransferCommand;
import dev.yefymovych.ledger.service.TransferCommandInput;
import dev.yefymovych.ledger.service.TransferResult;
import dev.yefymovych.ledger.service.TransferService;

/**
 * The concurrency scenarios, written once and run against H2 (ConcurrentTransfersTest) and
 * against a real PostgreSQL (PostgresConcurrencyTest). No sleeps are used for synchronisation:
 * threads wait on a start latch so they begin at the same moment, and results are collected
 * through Futures with a generous timeout, so a deadlock fails the test instead of hanging it.
 */
public class ConcurrencyScenarios {

    private static final long TIMEOUT_SECONDS = 90;

    private final AccountService accountService;
    private final TransferService transferService;
    private final AuditService auditService;
    private final TransferRepository transferRepository;
    private final LedgerEntryRepository ledgerEntryRepository;

    public ConcurrencyScenarios(AccountService accountService, TransferService transferService,
                                AuditService auditService, TransferRepository transferRepository,
                                LedgerEntryRepository ledgerEntryRepository) {
        this.accountService = accountService;
        this.transferService = transferService;
        this.auditService = auditService;
        this.transferRepository = transferRepository;
        this.ledgerEntryRepository = ledgerEntryRepository;
    }

    /** 8 threads, 400 random transfers among 6 accounts. */
    public void randomTransfersKeepTheLedgerConsistent() throws Exception {
        int accountCount = 6;
        int threads = 8;
        int transfersPerThread = 50;
        List<Account> accounts = new ArrayList<>();
        for (int i = 0; i < accountCount; i++) {
            accounts.add(fundedAccount("USD", "500.00"));
        }
        List<Long> ids = accounts.stream().map(Account::getId).toList();
        BigDecimal totalBefore = new BigDecimal("3000.00");

        AtomicInteger succeeded = new AtomicInteger();
        AtomicInteger rejectedForFunds = new AtomicInteger();
        CountDownLatch start = new CountDownLatch(1);
        List<Callable<Void>> workers = new ArrayList<>();
        for (int t = 0; t < threads; t++) {
            Random random = new Random(1000 + t);
            workers.add(() -> {
                start.await();
                for (int i = 0; i < transfersPerThread; i++) {
                    int from = random.nextInt(accountCount);
                    int to = (from + 1 + random.nextInt(accountCount - 1)) % accountCount;
                    BigDecimal amount = BigDecimal.valueOf(100 + random.nextInt(40_000), 2); // 1.00 .. 400.99
                    try {
                        transferService.execute(UUID.randomUUID().toString(),
                                new TransferCommand(ids.get(from), ids.get(to), amount, "USD", null));
                        succeeded.incrementAndGet();
                    } catch (InsufficientFundsException expected) {
                        rejectedForFunds.incrementAndGet();
                    }
                }
                return null;
            });
        }
        runAll(workers, threads, start);

        assertThat(succeeded.get() + rejectedForFunds.get()).isEqualTo(threads * transfersPerThread);
        BigDecimal totalAfter = BigDecimal.ZERO;
        for (Long id : ids) {
            BigDecimal balance = accountService.get(id).getBalance();
            assertThat(balance.signum()).as("balance of account %d", id).isGreaterThanOrEqualTo(0);
            totalAfter = totalAfter.add(balance);
        }
        assertThat(totalAfter).isEqualByComparingTo(totalBefore);
        // 6 deposit credits + 2 entries for every transfer that succeeded.
        assertThat(ledgerEntryRepository.countByAccountIdIn(ids)).isEqualTo(accountCount + 2L * succeeded.get());
        assertThat(auditService.trialBalance().balanced()).isTrue();
    }

    /** A to B and B to A at the same time, many times. Without lock ordering this deadlocks. */
    public void oppositeTransfersDoNotDeadlock() throws Exception {
        int pairs = 300;
        Account a = fundedAccount("EUR", "10000.00");
        Account b = fundedAccount("EUR", "10000.00");

        CountDownLatch start = new CountDownLatch(1);
        List<Callable<Void>> workers = new ArrayList<>();
        for (int i = 0; i < pairs; i++) {
            workers.add(() -> {
                start.await();
                move(a, b);
                return null;
            });
            workers.add(() -> {
                start.await();
                move(b, a);
                return null;
            });
        }
        runAll(workers, 16, start);

        // Every A to B has a matching B to A of the same amount, so both are back where they started.
        assertThat(accountService.get(a.getId()).getBalance()).isEqualByComparingTo("10000.00");
        assertThat(accountService.get(b.getId()).getBalance()).isEqualByComparingTo("10000.00");
        // 1 deposit + 300 transfers out + 300 transfers in, per account.
        assertThat(ledgerEntryRepository.countByAccountIdIn(List.of(a.getId(), b.getId()))).isEqualTo(2L * (1 + 2 * pairs) );
        assertThat(auditService.trialBalance().balanced()).isTrue();
    }

    /** The same request with the same key from 10 threads at once: one transfer, ten successes. */
    public void identicalRequestsWithTheSameKeyCreateExactlyOneTransfer() throws Exception {
        int threads = 10;
        Account from = fundedAccount("USD", "100.00");
        Account to = newAccount("USD");
        String key = UUID.randomUUID().toString();
        // 60 of 100: a second real transfer would fail with insufficient funds.
        TransferCommand command = new TransferCommand(from.getId(), to.getId(), new BigDecimal("60.00"), "USD", "race");

        CountDownLatch start = new CountDownLatch(1);
        List<Callable<TransferResult>> workers = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            workers.add(() -> {
                start.await();
                return transferService.execute(key, command);
            });
        }
        List<TransferResult> results = runAll(workers, threads, start);

        assertThat(results).hasSize(threads);
        assertThat(results.stream().filter(TransferResult::created).count()).isEqualTo(1);
        assertThat(results.stream().map(r -> r.transfer().getId()).distinct().count()).isEqualTo(1);
        Long transferId = results.get(0).transfer().getId();
        assertThat(ledgerEntryRepository.findByTransferIdOrderById(transferId)).hasSize(2);
        assertThat(accountService.get(from.getId()).getBalance()).isEqualByComparingTo("40.00");
        assertThat(accountService.get(to.getId()).getBalance()).isEqualByComparingTo("60.00");
    }

    /**
     * Same key, but two different requests that touch different accounts, so the account locks
     * do not serialise them. Only the UNIQUE constraint can pick the winner.
     */
    public void sameKeyWithDifferentBodiesProducesOneTransferAndConflicts() throws Exception {
        int threads = 10;
        Account fromOne = fundedAccount("USD", "100.00");
        Account toOne = newAccount("USD");
        Account fromTwo = fundedAccount("USD", "100.00");
        Account toTwo = newAccount("USD");
        String key = UUID.randomUUID().toString();
        TransferCommand one = new TransferCommand(fromOne.getId(), toOne.getId(), new BigDecimal("10.00"), "USD", null);
        TransferCommand two = new TransferCommand(fromTwo.getId(), toTwo.getId(), new BigDecimal("10.00"), "USD", null);

        CountDownLatch start = new CountDownLatch(1);
        List<Callable<Object>> workers = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            TransferCommand mine = (i % 2 == 0) ? one : two;
            workers.add(() -> {
                start.await();
                try {
                    return transferService.execute(key, mine);
                } catch (IdempotencyConflictException conflict) {
                    return conflict;
                }
            });
        }
        List<Object> outcomes = runAll(workers, threads, start);

        List<TransferResult> successes = outcomes.stream().filter(TransferResult.class::isInstance)
                .map(TransferResult.class::cast).toList();
        long conflicts = outcomes.stream().filter(IdempotencyConflictException.class::isInstance).count();
        assertThat(successes.size() + conflicts).isEqualTo(threads);
        assertThat(successes.stream().filter(TransferResult::created).count()).isEqualTo(1);
        assertThat(successes.stream().map(r -> r.transfer().getId()).distinct().count()).isEqualTo(1);
        assertThat(conflicts).isGreaterThan(0);
        // Exactly one of the two requests moved 10.00; the other one moved nothing.
        BigDecimal moved = accountService.get(toOne.getId()).getBalance().add(accountService.get(toTwo.getId()).getBalance());
        assertThat(moved).isEqualByComparingTo("10.00");
        assertThat(transferRepository.findByIdempotencyKey(key)).isPresent();
    }

    /** The trial balance, read while transfers are running, must never show a difference. */
    public void trialBalanceStaysBalancedWhileTransfersRun() throws Exception {
        Account a = fundedAccount("GBP", "1000.00");
        Account b = fundedAccount("GBP", "1000.00");
        int transfers = 150;

        CountDownLatch start = new CountDownLatch(1);
        List<Callable<Void>> workers = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            workers.add(() -> {
                start.await();
                for (int n = 0; n < transfers / 4; n++) {
                    move(a, b);
                    move(b, a);
                }
                return null;
            });
        }
        AtomicInteger unbalancedReports = new AtomicInteger();
        AtomicInteger reports = new AtomicInteger();
        workers.add(() -> {
            start.await();
            for (int n = 0; n < 40; n++) {
                reports.incrementAndGet();
                if (!auditService.trialBalance().balanced()) {
                    unbalancedReports.incrementAndGet();
                }
            }
            return null;
        });
        runAll(workers, 5, start);

        assertThat(reports.get()).isEqualTo(40);
        assertThat(unbalancedReports.get()).isZero();
    }

    // ---- helpers ------------------------------------------------------------------------------

    private void move(Account from, Account to) {
        transferService.execute(UUID.randomUUID().toString(),
                new TransferCommand(from.getId(), to.getId(), new BigDecimal("1.00"), from.getCurrency(), null));
    }

    private Account newAccount(String currency) {
        return accountService.create("owner-" + UUID.randomUUID(), currency);
    }

    private Account fundedAccount(String currency, String amount) {
        Account account = newAccount(currency);
        transferService.deposit(account.getId(), new TransferCommandInput(new BigDecimal(amount), null),
                UUID.randomUUID().toString());
        return accountService.get(account.getId());
    }

    /**
     * Runs all workers on a pool, releases them together through the start latch and waits for
     * every result. A deadlock shows up as a TimeoutException, an exception in any worker is
     * rethrown here and fails the test.
     */
    private <T> List<T> runAll(List<Callable<T>> workers, int poolSize, CountDownLatch start) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(poolSize);
        try {
            List<Future<T>> futures = new ArrayList<>();
            for (Callable<T> worker : workers) {
                futures.add(pool.submit(worker));
            }
            start.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> future : futures) {
                results.add(future.get(TIMEOUT_SECONDS, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }
}
