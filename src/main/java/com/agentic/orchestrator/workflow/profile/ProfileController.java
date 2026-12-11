package com.agentic.orchestrator.workflow.profile;

import com.agentic.orchestrator.common.dto.ApiResponse;
import com.agentic.orchestrator.workflow.profile.ProfileDtos.*;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/customers/{customerId}")
public class ProfileController {

    private final ProfileService service;

    public ProfileController(ProfileService service) {
        this.service = service;
    }

    @GetMapping
    public ApiResponse<ProfileView> profile(@PathVariable String customerId) {
        return ApiResponse.ok(service.getProfile(customerId));
    }

    @GetMapping("/addresses")
    public ApiResponse<List<AddressView>> addresses(@PathVariable String customerId) {
        return ApiResponse.ok(service.getAddresses(customerId));
    }

    @PutMapping("/addresses")
    public ApiResponse<AddressView> updateAddress(@PathVariable String customerId, @RequestBody AddressUpdate body) {
        return ApiResponse.ok(service.updateAddress(customerId, body));
    }

    @PutMapping("/contact")
    public ApiResponse<Map<String, Object>> updateContact(@PathVariable String customerId, @RequestBody ContactUpdate body) {
        return ApiResponse.ok(service.updateContact(customerId, body));
    }

    @GetMapping("/kyc")
    public ApiResponse<KycView> kyc(@PathVariable String customerId) {
        return ApiResponse.ok(service.getKyc(customerId));
    }
}

