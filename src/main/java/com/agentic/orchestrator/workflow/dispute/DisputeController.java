package com.agentic.orchestrator.workflow.dispute;

import com.agentic.orchestrator.common.dto.ApiResponse;
import com.agentic.orchestrator.workflow.dispute.DisputeDtos.*;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api")
public class DisputeController {

    private final DisputeService service;

    public DisputeController(DisputeService service) {
        this.service = service;
    }

    public record CreateBody(String customerId, String transactionId, String reasonCode, String description) {}

    public record DocumentBody(String customerId, String fileName, String note) {}

    @PostMapping("/disputes")
    public ApiResponse<DisputeView> create(@RequestBody CreateBody b) {
        return ApiResponse.ok(service.create(b.customerId(), b.transactionId(), b.reasonCode(), b.description()));
    }

    @GetMapping("/disputes")
    public ApiResponse<List<DisputeView>> list(@RequestParam String customerId) {
        return ApiResponse.ok(service.list(customerId));
    }

    @GetMapping("/disputes/{disputeId}")
    public ApiResponse<DisputeView> details(@PathVariable String disputeId, @RequestParam String customerId) {
        return ApiResponse.ok(service.details(customerId, disputeId));
    }

    @PostMapping("/disputes/{disputeId}/documents")
    public ApiResponse<DisputeView> addDocument(@PathVariable String disputeId, @RequestBody DocumentBody b) {
        return ApiResponse.ok(service.addDocument(b.customerId(), disputeId, b.fileName(), b.note()));
    }

    /** Bank-side simulation (POC): sets the dispute status and resolution. */
    @PostMapping("/admin/disputes/{disputeId}/status")
    public ApiResponse<DisputeView> adminUpdate(@PathVariable String disputeId, @RequestParam DisputeStatus status,
                                                @RequestParam(required = false) String resolution) {
        return ApiResponse.ok(service.updateStatus(disputeId, status, resolution));
    }
}
