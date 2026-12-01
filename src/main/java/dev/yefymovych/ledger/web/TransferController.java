package dev.yefymovych.ledger.web;

import java.net.URI;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import dev.yefymovych.ledger.service.TransferCommand;
import dev.yefymovych.ledger.service.TransferResult;
import dev.yefymovych.ledger.service.TransferService;
import dev.yefymovych.ledger.web.dto.TransferRequest;
import dev.yefymovych.ledger.web.dto.TransferResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@RestController
@RequestMapping("/api/transfers")
public class TransferController {

    private final TransferService transferService;

    public TransferController(TransferService transferService) {
        this.transferService = transferService;
    }

    @PostMapping
    public ResponseEntity<TransferResponse> create(
            @RequestHeader("Idempotency-Key") @NotBlank @Size(max = 100) String idempotencyKey,
            @Valid @RequestBody TransferRequest request) {
        var command = new TransferCommand(request.fromAccountId(), request.toAccountId(),
                request.amount(), request.currency(), request.description());
        return respond(transferService.execute(idempotencyKey, command));
    }

    @GetMapping("/{id}")
    public TransferResponse get(@PathVariable Long id) {
        return TransferResponse.from(transferService.get(id));
    }

    /** 201 Created for a new transfer, 200 OK when an Idempotency-Key replay returns the original. */
    static ResponseEntity<TransferResponse> respond(TransferResult result) {
        TransferResponse body = TransferResponse.from(result.transfer());
        if (result.created()) {
            return ResponseEntity.created(URI.create("/api/transfers/" + body.id())).body(body);
        }
        return ResponseEntity.ok(body);
    }
}
