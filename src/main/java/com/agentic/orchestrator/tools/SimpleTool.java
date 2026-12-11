package com.agentic.orchestrator.tools;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.Map;
import java.util.function.BiFunction;

/**
 * Lambda-based ToolDefinition so each domain declares its tools in a few lines.
 */
public final class SimpleTool implements ToolDefinition {

    private final ToolSpec spec;
    private final BiFunction<ToolContext, JsonNode, Object> handler;
    private final BiFunction<ToolContext, JsonNode, Map<String, Object>> previewer;

    private SimpleTool(ToolSpec spec, BiFunction<ToolContext, JsonNode, Object> handler,
                       BiFunction<ToolContext, JsonNode, Map<String, Object>> previewer) {
        this.spec = spec;
        this.handler = handler;
        this.previewer = previewer;
    }

    @Override
    public ToolSpec spec() {
        return spec;
    }

    @Override
    public Object execute(ToolContext ctx, JsonNode args) {
        return handler.apply(ctx, args);
    }

    @Override
    public Map<String, Object> preview(ToolContext ctx, JsonNode args) {
        if (previewer == null) return ToolDefinition.super.preview(ctx, args);
        return previewer.apply(ctx, args);
    }

    public static Builder read(String name, String domain, String description) {
        return new Builder(name, domain, description, true);
    }

    /** Write tools always require confirmation. */
    public static Builder write(String name, String domain, String description) {
        return new Builder(name, domain, description, false);
    }

    public static final class Builder {
        private final String name;
        private final String domain;
        private final String description;
        private final boolean readOnly;
        private Map<String, Object> parameters = Schema.object().build();
        private long timeoutMs = 0;
        private BiFunction<ToolContext, JsonNode, Map<String, Object>> previewer;

        private Builder(String name, String domain, String description, boolean readOnly) {
            this.name = name;
            this.domain = domain;
            this.description = description;
            this.readOnly = readOnly;
        }

        public Builder params(Schema schema) {
            this.parameters = schema.build();
            return this;
        }

        public Builder timeoutMs(long ms) {
            this.timeoutMs = ms;
            return this;
        }

        public Builder preview(BiFunction<ToolContext, JsonNode, Map<String, Object>> previewer) {
            this.previewer = previewer;
            return this;
        }

        public SimpleTool handler(BiFunction<ToolContext, JsonNode, Object> handler) {
            if (!readOnly && previewer == null) {
                throw new IllegalStateException("Write tool " + name + " needs a preview");
            }
            ToolSpec spec = new ToolSpec(name, description, domain, parameters, readOnly, !readOnly, timeoutMs);
            return new SimpleTool(spec, handler, previewer);
        }
    }
}
