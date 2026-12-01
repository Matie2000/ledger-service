package dev.yefymovych.ledger.web;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import dev.yefymovych.ledger.service.AuditService;
import dev.yefymovych.ledger.service.TrialBalanceReport;

@RestController
@RequestMapping("/api/audit")
public class AuditController {

    private final AuditService auditService;

    public AuditController(AuditService auditService) {
        this.auditService = auditService;
    }

    @GetMapping("/trial-balance")
    public TrialBalanceReport trialBalance() {
        return auditService.trialBalance();
    }
}
