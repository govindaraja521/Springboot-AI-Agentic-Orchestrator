package com.agentic.orchestrator.tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Validates LLM-supplied arguments against the declared schema.
 * A customerId argument is dropped: the customer always comes from the trusted context.
 */
@Component
public class ToolArgumentValidator {

    private static final int MAX_STRING = 500;
    private static final int MAX_ARRAY = 50;

    private final ObjectMapper mapper;

    public ToolArgumentValidator(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    @SuppressWarnings("unchecked")
    public ObjectNode validate(ToolSpec spec, JsonNode raw) {
        if (raw != null && !raw.isNull() && !raw.isObject()) {
            throw new ToolArgumentException("Arguments must be a JSON object.");
        }
        ObjectNode in = raw == null || raw.isNull() ? mapper.createObjectNode() : (ObjectNode) raw.deepCopy();
        in.remove("customerId");
        in.remove("customer_id");

        Map<String, Object> props = (Map<String, Object>) spec.parameters().get("properties");
        List<String> required = (List<String>) spec.parameters().get("required");
        List<String> errors = new ArrayList<>();

        Iterator<String> names = in.fieldNames();
        while (names.hasNext()) {
            String n = names.next();
            if (!props.containsKey(n)) errors.add("unknown argument '" + n + "'");
        }
        for (String r : required) {
            JsonNode v = in.get(r);
            if (v == null || v.isNull() || (v.isTextual() && v.asText().isBlank())) {
                errors.add("missing required argument '" + r + "'");
            }
        }
        for (Map.Entry<String, Object> e : props.entrySet()) {
            JsonNode v = in.get(e.getKey());
            if (v == null || v.isNull()) {
                in.remove(e.getKey());
                continue;
            }
            checkType(e.getKey(), (Map<String, Object>) e.getValue(), v, errors);
        }
        if (!errors.isEmpty()) {
            throw new ToolArgumentException("Invalid arguments for " + spec.name() + ": " + String.join("; ", errors));
        }
        return in;
    }

    @SuppressWarnings("unchecked")
    private void checkType(String name, Map<String, Object> def, JsonNode v, List<String> errors) {
        String type = (String) def.get("type");
        switch (type) {
            case "string" -> {
                if (!v.isTextual()) {
                    errors.add(name + " must be a string");
                    return;
                }
                String s = v.asText();
                if (s.length() > MAX_STRING) errors.add(name + " is too long");
                if ("date".equals(def.get("format"))) {
                    try {
                        LocalDate.parse(s);
                    } catch (DateTimeParseException ex) {
                        errors.add(name + " must be a date in YYYY-MM-DD format");
                    }
                }
                List<String> allowed = (List<String>) def.get("enum");
                if (allowed != null && !allowed.contains(s)) {
                    errors.add(name + " must be one of " + allowed);
                }
            }
            case "integer" -> {
                if (!v.isIntegralNumber()) errors.add(name + " must be an integer");
            }
            case "number" -> {
                if (!v.isNumber()) errors.add(name + " must be a number");
            }
            case "boolean" -> {
                if (!v.isBoolean()) errors.add(name + " must be a boolean");
            }
            case "array" -> {
                if (!v.isArray()) {
                    errors.add(name + " must be an array");
                    return;
                }
                if (v.size() > MAX_ARRAY) errors.add(name + " has too many items");
                for (JsonNode item : v) {
                    if (!item.isTextual() || item.asText().length() > MAX_STRING) {
                        errors.add(name + " must contain only short strings");
                        break;
                    }
                }
            }
            default -> errors.add(name + " has an unsupported type");
        }
    }
}
