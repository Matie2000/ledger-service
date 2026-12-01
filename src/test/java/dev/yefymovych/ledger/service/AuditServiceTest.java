package dev.yefymovych.ledger.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import dev.yefymovych.ledger.IntegrationTestSupport;
import dev.yefymovych.ledger.domain.Account;

class AuditServiceTest extends IntegrationTestSupport {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void ledgerIsBalancedAfterDepositsTransfersAndWithdrawals() {
        Account alice = fundedAccount("USD", "500.00");
        Account bob = fundedAccount("USD", "20.00");
        transfer(alice, bob, "123.45");
        transferService.withdraw(bob.getId(), new TransferCommandInput(money("3.21"), null), newKey());

        TrialBalanceReport report = auditService.trialBalance();

        assertThat(report.balanced()).isTrue();
        assertThat(report.inconsistentAccountIds()).isEmpty();
        CurrencyTrialBalance usd = report.currencies().stream()
                .filter(row -> row.currency().equals("USD")).findFirst().orElseThrow();
        assertThat(usd.totalBalance()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(usd.totalDebits()).isEqualByComparingTo(usd.totalCredits());
        assertThat(usd.balanced()).isTrue();
    }

    @Test
    void everyCurrencyWithAnExternalAccountAppearsInTheReport() {
        TrialBalanceReport report = auditService.trialBalance();

        assertThat(report.currencies()).extracting(CurrencyTrialBalance::currency)
                .contains("USD", "EUR", "GBP", "CHF", "PLN", "UAH");
    }

    @Test
    void tamperedBalanceIsDetected() {
        Account alice = fundedAccount("PLN", "10.00");
        jdbcTemplate.update("UPDATE accounts SET balance = balance + 5.00 WHERE id = ?", alice.getId());
        try {
            TrialBalanceReport report = auditService.trialBalance();

            assertThat(report.balanced()).isFalse();
            assertThat(report.inconsistentAccountIds()).contains(alice.getId());
            CurrencyTrialBalance pln = report.currencies().stream()
                    .filter(row -> row.currency().equals("PLN")).findFirst().orElseThrow();
            assertThat(pln.balanced()).isFalse();
            assertThat(pln.totalBalance()).isEqualByComparingTo("5.00");
        } finally {
            jdbcTemplate.update("UPDATE accounts SET balance = balance - 5.00 WHERE id = ?", alice.getId());
        }
        assertThat(auditService.trialBalance().balanced()).isTrue();
    }
}
