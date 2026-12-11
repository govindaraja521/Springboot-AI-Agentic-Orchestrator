package com.agentic.orchestrator.admin;

import com.agentic.orchestrator.audit.ToolExecutionAudit;
import com.agentic.orchestrator.audit.ToolExecutionAuditRepository;
import com.agentic.orchestrator.common.CustomerDirectory;
import com.agentic.orchestrator.common.CustomerDirectory.CustomerSummary;
import com.agentic.orchestrator.common.dto.ApiResponse;
import com.agentic.orchestrator.orchestration.FaultInjectionService;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Set;

/** Demo helpers for the POC: customer list for the UI, outage simulation, audit trail. */
@RestController
@RequestMapping("/api")
public class AdminController {

    private final CustomerDirectory customers;
    private final FaultInjectionService faults;
    private final ToolExecutionAuditRepository audit;

    public AdminController(CustomerDirectory customers, FaultInjectionService faults, ToolExecutionAuditRepository audit) {
        this.customers = customers;
        this.faults = faults;
        this.audit = audit;
    }

    @GetMapping("/ui/customers")
    public ApiResponse<List<CustomerSummary>> customers() {
        return ApiResponse.ok(customers.all());
    }

    @GetMapping("/admin/faults")
    public ApiResponse<Set<String>> activeFaults() {
        return ApiResponse.ok(faults.active());
    }

    /** Makes a domain workflow time out (enabled=true) or recover (enabled=false). */
    @PostMapping("/admin/faults/{domain}")
    public ApiResponse<Set<String>> setFault(@PathVariable String domain, @RequestParam boolean enabled) {
        faults.set(domain, enabled);
        return ApiResponse.ok(faults.active());
    }

    @GetMapping("/admin/audit")
    public ApiResponse<List<ToolExecutionAudit>> audit(@RequestParam String customerId,
                                                       @RequestParam(defaultValue = "50") int limit) {
        return ApiResponse.ok(audit.findByCustomerIdOrderByCreatedAtDesc(customerId, PageRequest.of(0, Math.min(Math.max(limit, 1), 200))));
    }
}