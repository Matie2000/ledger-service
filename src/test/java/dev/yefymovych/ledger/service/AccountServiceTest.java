package dev.yefymovych.ledger.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.yefymovych.ledger.IntegrationTestSupport;
import dev.yefymovych.ledger.domain.Account;
import dev.yefymovych.ledger.error.BusinessRuleException;
import dev.yefymovych.ledger.error.NotFoundException;

class AccountServiceTest extends IntegrationTestSupport {

    @Test
    void createdAccountStartsEmptyWithScaleTwoBalance() {
        Account account = accountService.create("Alice", "USD");

        assertThat(account.getId()).isNotNull();
        assertThat(account.getBalance()).isEqualTo(new BigDecimal("0.00"));
        assertThat(account.getBalance().scale()).isEqualTo(2);
        assertThat(account.isSystemAccount()).isFalse();
        assertThat(account.getCreatedAt()).isNotNull();
    }

    @Test
    void ownerNameIsTrimmed() {
        assertThat(accountService.create("  Alice  ", "USD").getOwnerName()).isEqualTo("Alice");
    }

    @Test
    void nameExternalIsReservedInAnyCase() {
        assertThatThrownBy(() -> accountService.create("external", "USD"))
                .isInstanceOf(BusinessRuleException.class)
                .extracting(e -> ((BusinessRuleException) e).getCode()).isEqualTo("RESERVED_NAME");
    }

    @Test
    void currencyWithoutExternalAccountIsRejected() {
        assertThatThrownBy(() -> accountService.create("Alice", "XXX"))
                .isInstanceOf(BusinessRuleException.class)
                .extracting(e -> ((BusinessRuleException) e).getCode()).isEqualTo("UNSUPPORTED_CURRENCY");
    }

    @Test
    void unknownAccountIsNotFound() {
        assertThatThrownBy(() -> accountService.get(Long.MAX_VALUE)).isInstanceOf(NotFoundException.class);
    }

    @Test
    void everySupportedCurrencyHasExactlyOneExternalAccountSeededByFlyway() {
        for (String currency : List.of("USD", "EUR", "GBP", "CHF", "PLN", "UAH")) {
            Account external = accountRepository.findBySystemAccountTrueAndCurrency(currency).orElseThrow();
            assertThat(external.getOwnerName()).isEqualTo("EXTERNAL");
            assertThat(external.isSystemAccount()).isTrue();
        }
    }
}
