package com.agentic.orchestrator.workflow.statement;

import com.agentic.orchestrator.common.dto.ApiResponse;
import com.agentic.orchestrator.workflow.statement.StatementDtos.*;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/statements")
public class StatementController {

    private final StatementService service;

    public StatementController(StatementService service) {
        this.service = service;
    }

    @GetMapping("/accounts/{accountId}")
    public ApiResponse<List<StatementView>> forAccount(@PathVariable String accountId, @RequestParam String customerId) {
        return ApiResponse.ok(service.list(customerId, StatementType.ACCOUNT, accountId, null, null, null, false));
    }

    @GetMapping("/cards/{cardId}")
    public ApiResponse<List<StatementView>> forCard(@PathVariable String cardId, @RequestParam String customerId) {
        return ApiResponse.ok(service.list(customerId, StatementType.CARD, null, cardId, null, null, false));
    }

    @GetMapping("/{statementId}")
    public ApiResponse<StatementSummary> summary(@PathVariable String statementId, @RequestParam String customerId) {
        return ApiResponse.ok(service.summary(customerId, statementId));
    }

    @GetMapping("/{statementId}/download")
    public ResponseEntity<byte[]> download(@PathVariable String statementId, @RequestParam String customerId) {
        byte[] pdf = service.pdf(customerId, statementId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + statementId + ".pdf\"")
                .contentType(MediaType.APPLICATION_PDF).body(pdf);
    }
}
