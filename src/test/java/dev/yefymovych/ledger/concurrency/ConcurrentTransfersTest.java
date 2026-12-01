package dev.yefymovych.ledger.concurrency;

import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import dev.yefymovych.ledger.IntegrationTestSupport;

/** Concurrency scenarios against the default in-memory H2 database. */
@Timeout(value = 180, unit = TimeUnit.SECONDS)
class ConcurrentTransfersTest extends IntegrationTestSupport {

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
    void identicalRequestsWithTheSameKeyCreateExactlyOneTransfer() throws Exception {
        scenarios.identicalRequestsWithTheSameKeyCreateExactlyOneTransfer();
    }

    @Test
    void sameKeyWithDifferentBodiesProducesOneTransferAndConflicts() throws Exception {
        scenarios.sameKeyWithDifferentBodiesProducesOneTransferAndConflicts();
    }

    @Test
    void trialBalanceStaysBalancedWhileTransfersRun() throws Exception {
        scenarios.trialBalanceStaysBalancedWhileTransfersRun();
    }
}
