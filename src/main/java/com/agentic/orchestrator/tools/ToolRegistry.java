package com.agentic.orchestrator.tools;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Central registry of all business tools. Every ToolProvider bean contributes its tools.
 */
@Component
public class ToolRegistry {

    private static final Logger log = LoggerFactory.getLogger(ToolRegistry.class);

    private final Map<String, ToolDefinition> tools = new LinkedHashMap<>();
    private final ObjectMapper mapper;

    public ToolRegistry(List<ToolProvider> providers, ObjectMapper mapper) {
        this.mapper = mapper;
        for (ToolProvider provider : providers) {
            for (ToolDefinition tool : provider.tools()) {
                ToolDefinition previous = tools.put(tool.spec().name(), tool);
                if (previous != null) {
                    throw new IllegalStateException("Duplicate tool name: " + tool.spec().name());
                }
            }
        }
        log.info("Registered {} tools: {}", tools.size(), tools.keySet());
    }

    public Optional<ToolDefinition> find(String name) {
        return Optional.ofNullable(tools.get(name));
    }

    public Collection<ToolDefinition> all() {
        return tools.values();
    }

    /** Tool list in the OpenAI chat completions "tools" format. */
    public ArrayNode toOpenAiTools() {
        ArrayNode arr = mapper.createArrayNode();
        for (ToolDefinition t : tools.values()) {
            ToolSpec s = t.spec();
            ObjectNode fn = mapper.createObjectNode();
            fn.put("name", s.name());
            fn.put("description", s.description()
                    + (s.readOnly() ? "" : " This changes data: it is only prepared for the customer to confirm."));
            fn.set("parameters", mapper.valueToTree(s.parameters()));
            ObjectNode wrapper = mapper.createObjectNode();
            wrapper.put("type", "function");
            wrapper.set("function", fn);
            arr.add(wrapper);
        }
        return arr;
    }
}
