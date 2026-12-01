package dev.yefymovych.ledger.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;

import dev.yefymovych.ledger.IntegrationTestSupport;
import dev.yefymovych.ledger.domain.Account;
import dev.yefymovych.ledger.domain.EntryDirection;
import dev.yefymovych.ledger.domain.LedgerEntry;
import dev.yefymovych.ledger.error.NotFoundException;

class StatementServiceTest extends IntegrationTestSupport {

    @Test
    void entriesAreListedNewestFirstWithDirectionAndCounterparty() {
        Account alice = fundedAccount("USD", "100.00");
        Account bob = newAccount("USD");
        transfer(alice, bob, "10.00");
        transfer(bob, alice, "4.00");

        Page<LedgerEntry> page = statementService.statement(alice.getId(), 0, 10);

        assertThat(page.getContent()).hasSize(3);
        LedgerEntry newest = page.getContent().get(0);
        assertThat(newest.getDirection()).isEqualTo(EntryDirection.CREDIT);
        assertThat(newest.getAmount()).isEqualTo(money("4.00"));
        assertThat(newest.getCounterpartyAccountId()).isEqualTo(bob.getId());
        LedgerEntry middle = page.getContent().get(1);
        assertThat(middle.getDirection()).isEqualTo(EntryDirection.DEBIT);
        assertThat(middle.getAmount()).isEqualTo(money("10.00"));
        assertThat(page.getContent().get(2).getDirection()).isEqualTo(EntryDirection.CREDIT);
    }

    @Test
    void statementIsPaged() {
        Account alice = fundedAccount("USD", "100.00");
        Account bob = newAccount("USD");
        for (int i = 0; i < 4; i++) {
            transfer(alice, bob, "1.00");
        }

        Page<LedgerEntry> first = statementService.statement(alice.getId(), 0, 2);
        Page<LedgerEntry> last = statementService.statement(alice.getId(), 2, 2);

        assertThat(first.getTotalElements()).isEqualTo(5);   // 1 deposit + 4 debits
        assertThat(first.getTotalPages()).isEqualTo(3);
        assertThat(first.getContent()).hasSize(2);
        assertThat(last.getContent()).hasSize(1);
        assertThat(first.getContent().get(0).getId()).isGreaterThan(first.getContent().get(1).getId());
    }

    @Test
    void statementOfUnknownAccountIsNotFound() {
        assertThatThrownBy(() -> statementService.statement(Long.MAX_VALUE, 0, 10))
                .isInstanceOf(NotFoundException.class);
    }
}
