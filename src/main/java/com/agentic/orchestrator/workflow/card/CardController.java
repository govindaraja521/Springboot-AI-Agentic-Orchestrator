package com.agentic.orchestrator.workflow.card;

import com.agentic.orchestrator.common.dto.ApiResponse;
import com.agentic.orchestrator.workflow.card.CardDtos.*;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/cards")
public class CardController {

    private final CardService service;

    public CardController(CardService service) {
        this.service = service;
    }

    @GetMapping
    public ApiResponse<List<CardView>> list(@RequestParam String customerId) {
        return ApiResponse.ok(service.list(customerId));
    }

    @GetMapping("/{cardId}")
    public ApiResponse<CardView> details(@PathVariable String cardId, @RequestParam String customerId) {
        return ApiResponse.ok(service.details(customerId, cardId));
    }

    @GetMapping("/{cardId}/summary")
    public ApiResponse<CardSummary> summary(@PathVariable String cardId, @RequestParam String customerId) {
        return ApiResponse.ok(service.summary(customerId, cardId));
    }

    @PostMapping("/{cardId}/block")
    public ApiResponse<CardView> block(@PathVariable String cardId, @RequestParam String customerId) {
        return ApiResponse.ok(service.block(customerId, cardId));
    }

    @PostMapping("/{cardId}/replacement")
    public ApiResponse<Map<String, Object>> replacement(@PathVariable String cardId, @RequestParam String customerId,
                                                        @RequestParam(required = false) String reason) {
        return ApiResponse.ok(service.requestReplacement(customerId, cardId, reason));
    }
}
