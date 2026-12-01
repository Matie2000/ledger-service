package dev.yefymovych.ledger.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

import dev.yefymovych.ledger.error.InvalidAmountException;

class MoneyTest {

    @Test
    void validAmountsAreNormalisedToScaleTwo() {
        assertThat(Money.positive(new BigDecimal("100")).toPlainString()).isEqualTo("100.00");
        assertThat(Money.positive(new BigDecimal("10.5")).toPlainString()).isEqualTo("10.50");
        assertThat(Money.positive(new BigDecimal("0.01")).toPlainString()).isEqualTo("0.01");
        assertThat(Money.positive(new BigDecimal("7.25")).scale()).isEqualTo(2);
    }

    @Test
    void moreThanTwoDecimalsAreRejectedNotRounded() {
        for (String amount : new String[] {"10.001", "0.005", "1.230", "7.1234"}) {
            assertThatThrownBy(() -> Money.positive(new BigDecimal(amount)))
                    .as(amount)
                    .isInstanceOf(InvalidAmountException.class)
                    .hasMessageContaining("2 decimal places");
        }
    }

    @Test
    void zeroAndNegativeAmountsAreRejected() {
        for (String amount : new String[] {"0", "0.00", "-0.01", "-100"}) {
            assertThatThrownBy(() -> Money.positive(new BigDecimal(amount)))
                    .as(amount)
                    .isInstanceOf(InvalidAmountException.class)
                    .hasMessageContaining("greater than zero");
        }
    }

    @Test
    void nullIsRejected() {
        assertThatThrownBy(() -> Money.positive(null)).isInstanceOf(InvalidAmountException.class);
    }

    @Test
    void amountBeyondColumnCapacityIsRejected() {
        assertThatThrownBy(() -> Money.positive(new BigDecimal("100000000000000000.00")))
                .isInstanceOf(InvalidAmountException.class)
                .hasMessageContaining("too large");
        assertThat(Money.positive(new BigDecimal("99999999999999999.99"))).isNotNull();
    }

    @Test
    void decimalFractionsAddUpExactlyUnlikeDouble() {
        BigDecimal sum = Money.positive(new BigDecimal("0.10")).add(Money.positive(new BigDecimal("0.20")));

        assertThat(sum).isEqualTo(new BigDecimal("0.30"));
        assertThat(0.1 + 0.2).isNotEqualTo(0.3);
    }
}
