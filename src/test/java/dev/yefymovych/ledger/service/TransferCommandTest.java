package dev.yefymovych.ledger.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;

import org.junit.jupiter.api.Test;

import dev.yefymovych.ledger.domain.Transfer;
import dev.yefymovych.ledger.error.InvalidAmountException;

class TransferCommandTest {

    private static TransferCommand command(String amount, String description) {
        return new TransferCommand(1L, 2L, new BigDecimal(amount), "USD", description);
    }

    @Test
    void amountIsNormalisedAndInvalidAmountIsRejectedOnConstruction() {
        assertThat(command("5", null).amount().toPlainString()).isEqualTo("5.00");
        assertThatThrownBy(() -> command("1.999", null)).isInstanceOf(InvalidAmountException.class);
        assertThatThrownBy(() -> command("-1", null)).isInstanceOf(InvalidAmountException.class);
    }

    @Test
    void blankDescriptionBecomesNullAndTextIsTrimmed() {
        assertThat(command("1", "   ").description()).isNull();
        assertThat(command("1", "  rent ").description()).isEqualTo("rent");
    }

    @Test
    void describesOnlyTheTransferItWasCreatedFrom() {
        Transfer stored = new Transfer(1L, 2L, new BigDecimal("10.00"), "USD", "rent", "k", Instant.EPOCH);

        assertThat(command("10", "rent").describes(stored)).isTrue();
        assertThat(command("10.00", " rent ").describes(stored)).isTrue();
        assertThat(command("10.01", "rent").describes(stored)).isFalse();
        assertThat(command("10", "other").describes(stored)).isFalse();
        assertThat(new TransferCommand(2L, 1L, new BigDecimal("10"), "USD", "rent").describes(stored)).isFalse();
    }
}
