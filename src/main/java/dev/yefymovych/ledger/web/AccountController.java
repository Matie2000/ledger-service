package dev.yefymovych.ledger.web;

import java.net.URI;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import dev.yefymovych.ledger.domain.Account;
import dev.yefymovych.ledger.service.AccountService;
import dev.yefymovych.ledger.service.StatementService;
import dev.yefymovych.ledger.service.TransferCommandInput;
import dev.yefymovych.ledger.service.TransferService;
import dev.yefymovych.ledger.web.dto.AccountResponse;
import dev.yefymovych.ledger.web.dto.CreateAccountRequest;
import dev.yefymovych.ledger.web.dto.EntryResponse;
import dev.yefymovych.ledger.web.dto.MoneyRequest;
import dev.yefymovych.ledger.web.dto.PageResponse;
import dev.yefymovych.ledger.web.dto.TransferResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@RestController
@RequestMapping("/api/accounts")
public class AccountController {

    private final AccountService accountService;
    private final TransferService transferService;
    private final StatementService statementService;

    public AccountController(AccountService accountService, TransferService transferService,
                             StatementService statementService) {
        this.accountService = accountService;
        this.transferService = transferService;
        this.statementService = statementService;
    }

    @PostMapping
    public ResponseEntity<AccountResponse> create(@Valid @RequestBody CreateAccountRequest request) {
        Account account = accountService.create(request.ownerName(), request.currency());
        return ResponseEntity.created(URI.create("/api/accounts/" + account.getId()))
                .body(AccountResponse.from(account));
    }

    @GetMapping("/{id}")
    public AccountResponse get(@PathVariable Long id) {
        return AccountResponse.from(accountService.get(id));
    }

    @PostMapping("/{id}/deposits")
    public ResponseEntity<TransferResponse> deposit(
            @PathVariable Long id,
            @RequestHeader("Idempotency-Key") @NotBlank @Size(max = 100) String idempotencyKey,
            @Valid @RequestBody MoneyRequest request) {
        var input = new TransferCommandInput(request.amount(), request.description());
        return TransferController.respond(transferService.deposit(id, input, idempotencyKey));
    }

    @PostMapping("/{id}/withdrawals")
    public ResponseEntity<TransferResponse> withdraw(
            @PathVariable Long id,
            @RequestHeader("Idempotency-Key") @NotBlank @Size(max = 100) String idempotencyKey,
            @Valid @RequestBody MoneyRequest request) {
        var input = new TransferCommandInput(request.amount(), request.description());
        return TransferController.respond(transferService.withdraw(id, input, idempotencyKey));
    }

    @GetMapping("/{id}/entries")
    public PageResponse<EntryResponse> statement(
            @PathVariable Long id,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return PageResponse.from(statementService.statement(id, page, size), EntryResponse::from);
    }
}
