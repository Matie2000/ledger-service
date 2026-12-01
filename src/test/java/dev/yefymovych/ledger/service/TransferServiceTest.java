package dev.yefymovych.ledger.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doReturn;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import dev.yefymovych.ledger.IntegrationTestSupport;
import dev.yefymovych.ledger.domain.Account;
import dev.yefymovych.ledger.domain.EntryDirection;
import dev.yefymovych.ledger.domain.LedgerEntry;
import dev.yefymovych.ledger.domain.Transfer;
import dev.yefymovych.ledger.error.CurrencyMismatchException;
import dev.yefymovych.ledger.error.IdempotencyConflictException;
import dev.yefymovych.ledger.error.InsufficientFundsException;
import dev.yefymovych.ledger.error.NotFoundException;
import dev.yefymovych.ledger.error.SameAccountException;
import dev.yefymovych.ledger.repository.TransferRepository;

class TransferServiceTest extends IntegrationTestSupport {

    /** Spy on the real repository so one test can simulate losing an idempotency race. */
    @MockitoSpyBean
    private TransferRepository spiedTransferRepository;

    private TransferCommand command(Account from, Account to, String amount, String description) {
        return new TransferCommand(from.getId(), to.getId(), money(amount), from.getCurrency(), description);
    }

    // ---- happy path ---------------------------------------------------------------------------

    @Test
    void transferMovesMoneyAndWritesOneDebitAndOneCreditEntry() {
        Account alice = fundedAccount("USD", "100.00");
        Account bob = newAccount("USD");

        TransferResult result = transferService.execute(newKey(), command(alice, bob, "30.50", "lunch"));

        assertThat(result.created()).isTrue();
        assertThat(balanceOf(alice)).isEqualTo(money("69.50"));
        assertThat(balanceOf(bob)).isEqualTo(money("30.50"));
        List<LedgerEntry> entries = ledgerEntryRepository.findByTransferIdOrderById(result.transfer().getId());
        assertThat(entries).hasSize(2);
        LedgerEntry debit = entries.stream().filter(e -> e.getDirection() == EntryDirection.DEBIT).findFirst().orElseThrow();
        LedgerEntry credit = entries.stream().filter(e -> e.getDirection() == EntryDirection.CREDIT).findFirst().orElseThrow();
        assertThat(debit.getAccountId()).isEqualTo(alice.getId());
        assertThat(debit.getCounterpartyAccountId()).isEqualTo(bob.getId());
        assertThat(credit.getAccountId()).isEqualTo(bob.getId());
        assertThat(credit.getCounterpartyAccountId()).isEqualTo(alice.getId());
        assertThat(debit.getAmount()).isEqualTo(money("30.50")).isEqualTo(credit.getAmount());
    }

    @Test
    void transferOfTheWholeBalanceIsAllowed() {
        Account alice = fundedAccount("USD", "25.00");
        Account bob = newAccount("USD");

        transfer(alice, bob, "25.00");

        assertThat(balanceOf(alice)).isEqualTo(money("0.00"));
        assertThat(balanceOf(bob)).isEqualTo(money("25.00"));
    }

    @Test
    void depositComesFromExternalWhichMayGoNegative() {
        // CHF is used by this test only, so EXTERNAL(CHF) can only ever decrease here.
        Account external = accountRepository.findBySystemAccountTrueAndCurrency("CHF").orElseThrow();
        BigDecimal externalBefore = external.getBalance();
        Account alice = newAccount("CHF");

        TransferResult result = transferService.deposit(alice.getId(),
                new TransferCommandInput(money("100.00"), null), newKey());

        assertThat(result.transfer().getFromAccountId()).isEqualTo(external.getId());
        assertThat(result.transfer().getDescription()).isEqualTo("Deposit");
        assertThat(balanceOf(alice)).isEqualTo(money("100.00"));
        BigDecimal externalAfter = balanceOf(external);
        assertThat(externalAfter).isEqualTo(externalBefore.subtract(money("100.00")));
        assertThat(externalAfter.signum()).isNegative();
    }

    @Test
    void withdrawalGoesToExternal() {
        Account alice = fundedAccount("EUR", "80.00");
        Account external = accountRepository.findBySystemAccountTrueAndCurrency("EUR").orElseThrow();

        TransferResult result = transferService.withdraw(alice.getId(),
                new TransferCommandInput(money("30.00"), "ATM"), newKey());

        assertThat(result.transfer().getToAccountId()).isEqualTo(external.getId());
        assertThat(result.transfer().getDescription()).isEqualTo("ATM");
        assertThat(balanceOf(alice)).isEqualTo(money("50.00"));
    }

    @Test
    void depositIntoTheExternalAccountItselfIsRejected() {
        Account external = accountRepository.findBySystemAccountTrueAndCurrency("GBP").orElseThrow();

        assertThatThrownBy(() -> transferService.deposit(external.getId(),
                new TransferCommandInput(money("1.00"), null), newKey()))
                .isInstanceOf(SameAccountException.class);
    }

    // ---- business rules -----------------------------------------------------------------------

    @Test
    void insufficientFundsIsRejectedAndNothingIsWritten() {
        Account alice = fundedAccount("USD", "10.00");
        Account bob = newAccount("USD");
        long entriesBefore = ledgerEntryRepository.countByAccountIdIn(List.of(alice.getId(), bob.getId()));
        String key = newKey();

        assertThatThrownBy(() -> transferService.execute(key, command(alice, bob, "10.01", null)))
                .isInstanceOf(InsufficientFundsException.class)
                .hasMessageContaining("insufficient funds");

        assertThat(balanceOf(alice)).isEqualTo(money("10.00"));
        assertThat(balanceOf(bob)).isEqualTo(money("0.00"));
        assertThat(ledgerEntryRepository.countByAccountIdIn(List.of(alice.getId(), bob.getId())))
                .isEqualTo(entriesBefore);
        assertThat(transferRepository.findByIdempotencyKey(key)).isEmpty();
    }

    @Test
    void currencyOfTransferMustMatchBothAccounts() {
        Account usd = fundedAccount("USD", "10.00");
        Account eur = newAccount("EUR");

        assertThatThrownBy(() -> transferService.execute(newKey(),
                new TransferCommand(usd.getId(), eur.getId(), money("5.00"), "USD", null)))
                .isInstanceOf(CurrencyMismatchException.class);
        assertThatThrownBy(() -> transferService.execute(newKey(),
                new TransferCommand(usd.getId(), newAccount("USD").getId(), money("5.00"), "EUR", null)))
                .isInstanceOf(CurrencyMismatchException.class);
        assertThat(balanceOf(usd)).isEqualTo(money("10.00"));
    }

    @Test
    void transferToTheSameAccountIsRejected() {
        Account alice = fundedAccount("USD", "10.00");

        assertThatThrownBy(() -> transferService.execute(newKey(), command(alice, alice, "1.00", null)))
                .isInstanceOf(SameAccountException.class);
        assertThat(balanceOf(alice)).isEqualTo(money("10.00"));
    }

    @Test
    void unknownSourceOrDestinationIsNotFound() {
        Account alice = fundedAccount("USD", "10.00");

        assertThatThrownBy(() -> transferService.execute(newKey(),
                new TransferCommand(Long.MAX_VALUE, alice.getId(), money("1.00"), "USD", null)))
                .isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> transferService.execute(newKey(),
                new TransferCommand(alice.getId(), Long.MAX_VALUE, money("1.00"), "USD", null)))
                .isInstanceOf(NotFoundException.class);
        assertThat(balanceOf(alice)).isEqualTo(money("10.00"));
    }

    @Test
    void unknownTransferIsNotFound() {
        assertThatThrownBy(() -> transferService.get(Long.MAX_VALUE)).isInstanceOf(NotFoundException.class);
    }

    // ---- idempotency --------------------------------------------------------------------------

    @Test
    void replayWithSameKeyAndBodyReturnsOriginalWithoutMovingMoneyAgain() {
        Account alice = fundedAccount("USD", "100.00");
        Account bob = newAccount("USD");
        String key = newKey();
        TransferCommand command = command(alice, bob, "40.00", "rent");

        TransferResult first = transferService.execute(key, command);
        TransferResult second = transferService.execute(key, command);

        assertThat(first.created()).isTrue();
        assertThat(second.created()).isFalse();
        assertThat(second.transfer().getId()).isEqualTo(first.transfer().getId());
        assertThat(balanceOf(alice)).isEqualTo(money("60.00"));
        assertThat(balanceOf(bob)).isEqualTo(money("40.00"));
        assertThat(ledgerEntryRepository.findByTransferIdOrderById(first.transfer().getId())).hasSize(2);
    }

    @Test
    void replayStillWorksAfterTheBalanceNoLongerCoversTheTransfer() {
        Account alice = fundedAccount("USD", "50.00");
        Account bob = newAccount("USD");
        String key = newKey();
        TransferResult first = transferService.execute(key, command(alice, bob, "50.00", null));

        // Alice is empty now; a retry must return the old transfer, not "insufficient funds".
        TransferResult retry = transferService.execute(key, command(alice, bob, "50.00", null));

        assertThat(retry.created()).isFalse();
        assertThat(retry.transfer().getId()).isEqualTo(first.transfer().getId());
    }

    @Test
    void sameKeyWithDifferentBodyIsAConflict() {
        Account alice = fundedAccount("USD", "100.00");
        Account bob = newAccount("USD");
        Account carol = newAccount("USD");
        String key = newKey();
        transferService.execute(key, command(alice, bob, "10.00", "rent"));

        assertThatThrownBy(() -> transferService.execute(key, command(alice, bob, "10.01", "rent")))
                .isInstanceOf(IdempotencyConflictException.class);
        assertThatThrownBy(() -> transferService.execute(key, command(alice, carol, "10.00", "rent")))
                .isInstanceOf(IdempotencyConflictException.class);
        assertThatThrownBy(() -> transferService.execute(key, command(alice, bob, "10.00", "other")))
                .isInstanceOf(IdempotencyConflictException.class);
        assertThat(balanceOf(alice)).isEqualTo(money("90.00"));
    }

    @Test
    void failedTransferDoesNotConsumeItsKey() {
        Account alice = newAccount("USD");
        Account bob = newAccount("USD");
        String key = newKey();
        TransferCommand command = command(alice, bob, "20.00", null);
        assertThatThrownBy(() -> transferService.execute(key, command)).isInstanceOf(InsufficientFundsException.class);

        transferService.deposit(alice.getId(), new TransferCommandInput(money("20.00"), null), newKey());
        TransferResult retry = transferService.execute(key, command);

        assertThat(retry.created()).isTrue();
        assertThat(balanceOf(bob)).isEqualTo(money("20.00"));
    }

    @Test
    void depositAndWithdrawalAreIdempotentToo() {
        Account alice = newAccount("USD");
        TransferCommandInput deposit = new TransferCommandInput(money("70.00"), null);
        String depositKey = newKey();
        String withdrawalKey = newKey();

        TransferResult firstDeposit = transferService.deposit(alice.getId(), deposit, depositKey);
        TransferResult secondDeposit = transferService.deposit(alice.getId(), deposit, depositKey);
        TransferResult firstWithdrawal = transferService.withdraw(alice.getId(), new TransferCommandInput(money("20.00"), null), withdrawalKey);
        TransferResult secondWithdrawal = transferService.withdraw(alice.getId(), new TransferCommandInput(money("20.00"), null), withdrawalKey);

        assertThat(secondDeposit.created()).isFalse();
        assertThat(secondDeposit.transfer().getId()).isEqualTo(firstDeposit.transfer().getId());
        assertThat(secondWithdrawal.created()).isFalse();
        assertThat(secondWithdrawal.transfer().getId()).isEqualTo(firstWithdrawal.transfer().getId());
        assertThat(balanceOf(alice)).isEqualTo(money("50.00"));
    }

    @Test
    void depositKeyReusedForAnotherAccountIsAConflict() {
        Account alice = newAccount("USD");
        Account bob = newAccount("USD");
        String key = newKey();
        TransferCommandInput input = new TransferCommandInput(money("5.00"), null);
        transferService.deposit(alice.getId(), input, key);

        assertThatThrownBy(() -> transferService.deposit(bob.getId(), input, key))
                .isInstanceOf(IdempotencyConflictException.class);
        assertThat(balanceOf(bob)).isEqualTo(money("0.00"));
    }

    @Test
    void loserOfAKeyRaceThatReachesTheUniqueConstraintGetsTheWinnersTransfer() {
        Account alice = fundedAccount("USD", "100.00");
        Account bob = newAccount("USD");
        String key = newKey();
        TransferCommand command = command(alice, bob, "10.00", null);
        Transfer winner = transferService.execute(key, command).transfer();

        // Make the two "is this key already used?" checks (fast path and the re-check under the
        // locks) miss, as if the winner had not committed yet. The INSERT then hits the UNIQUE
        // constraint; the third lookup, done after the violation, finds the winner.
        doReturn(Optional.empty()).doReturn(Optional.empty()).doReturn(Optional.of(winner))
                .when(spiedTransferRepository).findByIdempotencyKey(key);

        TransferResult loser = transferService.execute(key, command);

        assertThat(loser.created()).isFalse();
        assertThat(loser.transfer().getId()).isEqualTo(winner.getId());
        assertThat(balanceOf(alice)).isEqualTo(money("90.00"));
        assertThat(balanceOf(bob)).isEqualTo(money("10.00"));
    }
}
