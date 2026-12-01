package dev.yefymovych.ledger.concurrency;

import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import dev.yefymovych.ledger.repository.LedgerEntryRepository;
import dev.yefymovych.ledger.repository.TransferRepository;
import dev.yefymovych.ledger.service.AccountService;
import dev.yefymovych.ledger.service.AuditService;
import dev.yefymovych.ledger.service.TransferService;

/**
 * Reruns the concurrency and idempotency scenarios against a real PostgreSQL, where
 * SELECT ... FOR UPDATE and the UNIQUE constraint behave exactly as in production.
 * Skipped automatically when Docker is not available (for example on a laptop without it);
 * it runs in CI, where Docker is present.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@Timeout(value = 300, unit = TimeUnit.SECONDS)
class PostgresConcurrencyTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired
    private AccountService accountService;
    @Autowired
    private TransferService transferService;
    @Autowired
    private AuditService auditService;
    @Autowired
    private TransferRepository transferRepository;
    @Autowired
    private LedgerEntryRepository ledgerEntryRepository;

    private ConcurrencyScenarios scenarios;

    @BeforeEach
    void createScenarios() {
        scenarios = new ConcurrencyScenarios(accountService, transferService, auditService,
                transferRepository, ledgerEntryRepository);
    }

    @Test
    void randomTransfersFromEightThreadsKeepTheLedgerConsistent() throws Exception {
        scenarios.randomTransfersKeepTheLedgerConsistent();
    }

    @Test
    void oppositeTransfersDoNotDeadlock() throws Exception {
        scenarios.oppositeTransfersDoNotDeadlock();
    }

    @Test
    void idempotencyRacesProduceExactlyOneTransfer() throws Exception {
        scenarios.identicalRequestsWithTheSameKeyCreateExactlyOneTransfer();
        scenarios.sameKeyWithDifferentBodiesProducesOneTransferAndConflicts();
    }
}
