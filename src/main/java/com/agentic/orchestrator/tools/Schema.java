package com.agentic.orchestrator.tools;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Small builder for JSON-schema parameter definitions.
 */
public final class Schema {

    private final Map<String, Object> properties = new LinkedHashMap<>();
    private final List<String> required = new ArrayList<>();

    private Schema() {}

    public static Schema object() {
        return new Schema();
    }

    public Schema string(String name, String description, boolean isRequired) {
        return add(name, prop("string", description), isRequired);
    }

    public Schema date(String name, String description, boolean isRequired) {
        Map<String, Object> p = prop("string", description + " Format: YYYY-MM-DD.");
        p.put("format", "date");
        return add(name, p, isRequired);
    }

    public Schema integer(String name, String description, boolean isRequired) {
        return add(name, prop("integer", description), isRequired);
    }

    public Schema number(String name, String description, boolean isRequired) {
        return add(name, prop("number", description), isRequired);
    }

    public Schema bool(String name, String description, boolean isRequired) {
        return add(name, prop("boolean", description), isRequired);
    }

    public Schema enumeration(String name, String description, boolean isRequired, String... values) {
        Map<String, Object> p = prop("string", description);
        p.put("enum", List.of(values));
        return add(name, p, isRequired);
    }

    public Schema stringArray(String name, String description, boolean isRequired) {
        Map<String, Object> p = prop("array", description);
        p.put("items", Map.of("type", "string"));
        return add(name, p, isRequired);
    }

    public Map<String, Object> build() {
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("type", "object");
        s.put("properties", properties);
        s.put("required", required);
        s.put("additionalProperties", false);
        return s;
    }

    private Schema add(String name, Map<String, Object> p, boolean isRequired) {
        properties.put(name, p);
        if (isRequired) required.add(name);
        return this;
    }

    private static Map<String, Object> prop(String type, String description) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("type", type);
        p.put("description", description);
        return p;
    }
}
