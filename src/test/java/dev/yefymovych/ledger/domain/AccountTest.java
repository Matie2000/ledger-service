package dev.yefymovych.ledger.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import dev.yefymovych.ledger.error.InsufficientFundsException;

class AccountTest {

    private static Account accountWithBalance(String balance) {
        Account account = new Account("Alice", "USD", Instant.EPOCH);
        account.credit(new BigDecimal(balance));
        return account;
    }

    @Test
    void newAccountStartsAtZeroWithScaleTwo() {
        Account account = new Account("Alice", "USD", Instant.EPOCH);

        assertThat(account.getBalance()).isEqualTo(new BigDecimal("0.00"));
        assertThat(account.getBalance().scale()).isEqualTo(2);
    }

    @Test
    void debitReducesBalanceAndAllowsSpendingTheWholeBalance() {
        Account account = accountWithBalance("50.00");

        account.debit(new BigDecimal("50.00"));

        assertThat(account.getBalance()).isEqualTo(new BigDecimal("0.00"));
    }

    @Test
    void normalAccountCannotGoBelowZero() {
        Account account = accountWithBalance("10.00");

        assertThatThrownBy(() -> account.debit(new BigDecimal("10.01")))
                .isInstanceOf(InsufficientFundsException.class)
                .hasMessageContaining("insufficient funds");
        assertThat(account.getBalance()).isEqualTo(new BigDecimal("10.00"));
    }

    @Test
    void systemAccountMayGoNegative() {
        Account external = new Account("EXTERNAL", "USD", Instant.EPOCH);
        ReflectionTestUtils.setField(external, "systemAccount", true);

        external.debit(new BigDecimal("500.00"));

        assertThat(external.getBalance()).isEqualTo(new BigDecimal("-500.00"));
    }
}
