package dev.yefymovych.ledger.web;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import dev.yefymovych.ledger.IntegrationTestSupport;

/** The HTTP contract: status codes, problem-detail bodies, 201 vs 200 on replay. */
class ApiContractTest extends IntegrationTestSupport {

    private static final String PROBLEM_JSON = "application/problem+json";

    @Autowired
    private MockMvc mvc;

    private long createAccount(String currency) throws Exception {
        String body = mvc.perform(post("/api/accounts").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ownerName\":\"Alice\",\"currency\":\"" + currency + "\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return Long.parseLong(body.replaceAll(".*\"id\":(\\d+).*", "$1"));
    }

    private ResultActions deposit(long accountId, String key, String amount) throws Exception {
        return mvc.perform(post("/api/accounts/" + accountId + "/deposits")
                .header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\":" + amount + "}"));
    }

    private ResultActions transfer(String key, long from, long to, String amount, String currency) throws Exception {
        return mvc.perform(post("/api/transfers").header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"fromAccountId\":" + from + ",\"toAccountId\":" + to + ",\"amount\":" + amount
                        + ",\"currency\":\"" + currency + "\"}"));
    }

    @Test
    void createAccountReturns201WithLocationAndZeroBalance() throws Exception {
        mvc.perform(post("/api/accounts").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ownerName\":\"Alice\",\"currency\":\"USD\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", startsWith("/api/accounts/")))
                .andExpect(jsonPath("$.ownerName").value("Alice"))
                .andExpect(jsonPath("$.currency").value("USD"))
                .andExpect(jsonPath("$.balance").value(0.00))
                .andExpect(jsonPath("$.external").value(false));
    }

    @Test
    void invalidAccountRequestReturns400ProblemDetailWithFieldErrors() throws Exception {
        mvc.perform(post("/api/accounts").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ownerName\":\"\",\"currency\":\"usd\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.title").value("Validation failed"))
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors", hasSize(2)));
    }

    @Test
    void unknownAccountReturns404ProblemDetail() throws Exception {
        mvc.perform(get("/api/accounts/999999999"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mvc.perform(get("/api/transfers/999999999")).andExpect(status().isNotFound());
    }

    @Test
    void missingIdempotencyKeyReturns400() throws Exception {
        long account = createAccount("USD");

        mvc.perform(post("/api/accounts/" + account + "/deposits")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"amount\":10.00}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));
        mvc.perform(post("/api/transfers").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fromAccountId\":1,\"toAccountId\":2,\"amount\":1.00,\"currency\":\"USD\"}"))
                .andExpect(status().isBadRequest());
        deposit(account, " ", "10.00").andExpect(status().isBadRequest());
    }

    @Test
    void depositReturns201AndUpdatesTheBalance() throws Exception {
        long account = createAccount("USD");

        deposit(account, newKey(), "125.50")
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", startsWith("/api/transfers/")))
                .andExpect(jsonPath("$.amount").value(125.50))
                .andExpect(jsonPath("$.toAccountId").value(account))
                .andExpect(jsonPath("$.description").value("Deposit"));
        mvc.perform(get("/api/accounts/" + account))
                .andExpect(jsonPath("$.balance").value(125.50));
    }

    @Test
    void replayWithSameKeyAndBodyReturns200AndTheSameTransfer() throws Exception {
        long account = createAccount("USD");
        String key = newKey();

        String first = deposit(account, key, "10.00").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String second = deposit(account, key, "10.00").andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        org.assertj.core.api.Assertions.assertThat(second).isEqualTo(first);
        mvc.perform(get("/api/accounts/" + account)).andExpect(jsonPath("$.balance").value(10.00));
    }

    @Test
    void sameKeyWithDifferentBodyReturns409ProblemDetail() throws Exception {
        long account = createAccount("USD");
        String key = newKey();
        deposit(account, key, "10.00").andExpect(status().isCreated());

        deposit(account, key, "11.00")
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
    }

    @Test
    void transferReturns201ThenCanBeReadBack() throws Exception {
        long alice = createAccount("USD");
        long bob = createAccount("USD");
        deposit(alice, newKey(), "100.00").andExpect(status().isCreated());

        String location = transfer(newKey(), alice, bob, "40.00", "USD")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.fromAccountId").value(alice))
                .andReturn().getResponse().getHeader("Location");

        mvc.perform(get(location)).andExpect(status().isOk()).andExpect(jsonPath("$.amount").value(40.00));
        mvc.perform(get("/api/accounts/" + bob)).andExpect(jsonPath("$.balance").value(40.00));
    }

    @Test
    void insufficientFundsReturns422() throws Exception {
        long alice = createAccount("USD");
        long bob = createAccount("USD");

        transfer(newKey(), alice, bob, "1.00", "USD")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_FUNDS"))
                .andExpect(jsonPath("$.detail", containsString("insufficient funds")));
    }

    @Test
    void currencyMismatchSameAccountAndUnknownAccountAreRejected() throws Exception {
        long usd = createAccount("USD");
        long eur = createAccount("EUR");
        deposit(usd, newKey(), "10.00").andExpect(status().isCreated());

        transfer(newKey(), usd, eur, "1.00", "USD")
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("CURRENCY_MISMATCH"));
        transfer(newKey(), usd, usd, "1.00", "USD")
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("SAME_ACCOUNT"));
        transfer(newKey(), usd, 999999999, "1.00", "USD")
                .andExpect(status().isNotFound());
    }

    @Test
    void amountWithTooManyDecimalsZeroOrNegativeReturns400() throws Exception {
        long account = createAccount("USD");

        for (String amount : new String[] {"10.001", "0", "-5.00"}) {
            deposit(account, newKey(), amount)
                    .andExpect(status().isBadRequest())
                    .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                    .andExpect(jsonPath("$.errors[0].field").value("amount"));
        }
    }

    @Test
    void malformedJsonReturns400() throws Exception {
        long account = createAccount("USD");

        mvc.perform(post("/api/accounts/" + account + "/deposits").header("Idempotency-Key", newKey())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"amount\":\"abc\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));
    }

    @Test
    void statementIsPagedNewestFirstAndRejectsHugePages() throws Exception {
        long alice = createAccount("USD");
        long bob = createAccount("USD");
        deposit(alice, newKey(), "100.00").andExpect(status().isCreated());
        transfer(newKey(), alice, bob, "10.00", "USD").andExpect(status().isCreated());
        transfer(newKey(), bob, alice, "3.00", "USD").andExpect(status().isCreated());

        mvc.perform(get("/api/accounts/" + alice + "/entries?page=0&size=2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.content[0].direction").value("CREDIT"))
                .andExpect(jsonPath("$.content[0].amount").value(3.00))
                .andExpect(jsonPath("$.content[0].counterpartyAccountId").value(bob))
                .andExpect(jsonPath("$.content[1].direction").value("DEBIT"));
        mvc.perform(get("/api/accounts/" + alice + "/entries?size=101")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/accounts/999999999/entries")).andExpect(status().isNotFound());
    }

    @Test
    void withdrawalReturns201() throws Exception {
        long account = createAccount("EUR");
        deposit(account, newKey(), "50.00").andExpect(status().isCreated());

        mvc.perform(post("/api/accounts/" + account + "/withdrawals").header("Idempotency-Key", newKey())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"amount\":20.00,\"description\":\"ATM\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.description").value("ATM"));
        mvc.perform(get("/api/accounts/" + account)).andExpect(jsonPath("$.balance").value(30.00));
    }

    @Test
    void trialBalanceEndpointReportsBalanced() throws Exception {
        long account = createAccount("USD");
        deposit(account, newKey(), "10.00").andExpect(status().isCreated());

        mvc.perform(get("/api/audit/trial-balance"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balanced").value(true))
                .andExpect(jsonPath("$.inconsistentAccountIds", hasSize(0)))
                .andExpect(jsonPath("$.currencies[?(@.currency=='USD')].balanced").value(true))
                .andExpect(jsonPath("$.currencies[?(@.currency=='USD')].totalBalance").value(0.00));
    }
}
