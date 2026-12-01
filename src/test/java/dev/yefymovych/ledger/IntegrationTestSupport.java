package dev.yefymovych.ledger;

import java.math.BigDecimal;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;

import dev.yefymovych.ledger.domain.Account;
import dev.yefymovych.ledger.repository.AccountRepository;
import dev.yefymovych.ledger.repository.LedgerEntryRepository;
import dev.yefymovych.ledger.repository.TransferRepository;
import dev.yefymovych.ledger.service.AccountService;
import dev.yefymovych.ledger.service.AuditService;
import dev.yefymovych.ledger.service.StatementService;
import dev.yefymovych.ledger.service.TransferCommand;
import dev.yefymovych.ledger.service.TransferCommandInput;
import dev.yefymovych.ledger.service.TransferResult;
import dev.yefymovych.ledger.service.TransferService;

/**
 * Base class for tests that run against the whole application and the default in-memory H2.
 * Every test creates its own accounts, so tests never depend on each other's data and the
 * database does not have to be cleaned between tests.
 */
@SpringBootTest
@AutoConfigureMockMvc
public abstract class IntegrationTestSupport {

    @Autowired
    protected AccountService accountService;
    @Autowired
    protected TransferService transferService;
    @Autowired
    protected StatementService statementService;
    @Autowired
    protected AuditService auditService;
    @Autowired
    protected AccountRepository accountRepository;
    @Autowired
    protected TransferRepository transferRepository;
    @Autowired
    protected LedgerEntryRepository ledgerEntryRepository;

    protected static String newKey() {
        return UUID.randomUUID().toString();
    }

    protected Account newAccount(String currency) {
        return accountService.create("owner-" + UUID.randomUUID(), currency);
    }

    /** Creates an account and funds it with a deposit from EXTERNAL. */
    protected Account fundedAccount(String currency, String amount) {
        Account account = newAccount(currency);
        transferService.deposit(account.getId(), new TransferCommandInput(new BigDecimal(amount), null), newKey());
        return accountService.get(account.getId());
    }

    protected TransferResult transfer(Account from, Account to, String amount) {
        return transferService.execute(newKey(),
                new TransferCommand(from.getId(), to.getId(), new BigDecimal(amount), from.getCurrency(), null));
    }

    protected BigDecimal balanceOf(Account account) {
        return accountService.get(account.getId()).getBalance();
    }

    protected static BigDecimal money(String amount) {
        return new BigDecimal(amount);
    }
}
