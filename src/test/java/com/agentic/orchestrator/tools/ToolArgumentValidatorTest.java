package com.agentic.orchestrator.tools;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ToolArgumentValidatorTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private final ToolArgumentValidator validator = new ToolArgumentValidator(mapper);

    private final ToolSpec spec = new ToolSpec("t", "d", "x",
            Schema.object().string("accountId", "id", true)
                    .date("fromDate", "d", false)
                    .enumeration("status", "s", false, "FAILED", "SUCCESS")
                    .integer("limit", "l", false)
                    .stringArray("ids", "i", false).build(),
            true, false, 0);

    private ObjectNode json(String s) throws Exception {
        return (ObjectNode) mapper.readTree(s);
    }

    @Test
    void dropsCustomerIdSuppliedByTheModel() throws Exception {
        ObjectNode out = validator.validate(spec, json("{\"accountId\":\"ACC-1\",\"customerId\":\"C999\"}"));
        assertFalse(out.has("customerId"));
        assertEquals("ACC-1", out.get("accountId").asText());
    }

    @Test
    void rejectsMissingRequiredArgument() {
        ToolArgumentException e = assertThrows(ToolArgumentException.class, () -> validator.validate(spec, json("{}")));
        assertTrue(e.getMessage().contains("accountId"));
    }

    @Test
    void rejectsUnknownArgument() {
        assertThrows(ToolArgumentException.class, () -> validator.validate(spec, json("{\"accountId\":\"A\",\"sql\":\"drop table\"}")));
    }

    @Test
    void rejectsBadEnumDateAndType() {
        assertThrows(ToolArgumentException.class, () -> validator.validate(spec, json("{\"accountId\":\"A\",\"status\":\"WEIRD\"}")));
        assertThrows(ToolArgumentException.class, () -> validator.validate(spec, json("{\"accountId\":\"A\",\"fromDate\":\"11/2025\"}")));
        assertThrows(ToolArgumentException.class, () -> validator.validate(spec, json("{\"accountId\":\"A\",\"limit\":\"ten\"}")));
        assertThrows(ToolArgumentException.class, () -> validator.validate(spec, json("{\"accountId\":\"A\",\"ids\":[1,2]}")));
    }

    @Test
    void acceptsValidArguments() throws Exception {
        ObjectNode out = validator.validate(spec,
                json("{\"accountId\":\"A\",\"fromDate\":\"2026-01-31\",\"status\":\"FAILED\",\"limit\":5,\"ids\":[\"x\"]}"));
        assertEquals(5, out.get("limit").asInt());
    }
}