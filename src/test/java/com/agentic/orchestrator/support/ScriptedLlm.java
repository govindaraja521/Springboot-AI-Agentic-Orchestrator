package com.agentic.orchestrator.support;

import com.agentic.orchestrator.orchestration.llm.LlmClient;
import com.agentic.orchestrator.orchestration.llm.LlmResult;
import com.agentic.orchestrator.orchestration.llm.LlmToolCall;
import com.agentic.orchestrator.orchestration.llm.LlmUnavailableException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.function.Consumer;
import java.util.function.Function;

/** Test double for the LLM: plays back prepared answers and records what it was sent. */
public class ScriptedLlm implements LlmClient {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final ConcurrentLinkedDeque<Function<List<JsonNode>, LlmResult>> steps = new ConcurrentLinkedDeque<>();
    public final List<List<JsonNode>> seen = new ArrayList<>();
    private boolean down;

    public void reset() {
        steps.clear();
        seen.clear();
        down = false;
    }

    public void unavailable() {
        down = true;
    }

    public ScriptedLlm then(Function<List<JsonNode>, LlmResult> step) {
        steps.add(step);
        return this;
    }

    public ScriptedLlm thenCalls(LlmToolCall... calls) {
        return then(m -> calls(calls));
    }

    public ScriptedLlm thenText(String text) {
        return then(m -> text(text));
    }

    @Override
    public synchronized LlmResult chat(List<JsonNode> messages, JsonNode tools) {
        if (down) throw new LlmUnavailableException("simulated outage");
        seen.add(new ArrayList<>(messages));
        Function<List<JsonNode>, LlmResult> step = steps.poll();
        if (step == null) throw new AssertionError("LLM was called more often than the test scripted");
        return step.apply(messages);
    }

    @Override
    public LlmResult chatStream(List<JsonNode> messages, JsonNode tools, Consumer<String> onToken) {
        LlmResult r = chat(messages, tools);
        if (r.content() != null) onToken.accept(r.content());
        return r;
    }

    public static LlmToolCall call(String name, String args) {
        return new LlmToolCall("call_" + name + "_" + Math.abs(args.hashCode()), name, args);
    }

    public static LlmResult text(String text) {
        ObjectNode n = MAPPER.createObjectNode();
        n.put("role", "assistant");
        n.put("content", text);
        return new LlmResult(text, List.of(), n, 100, 20);
    }

    public static LlmResult calls(LlmToolCall... calls) {
        ObjectNode n = MAPPER.createObjectNode();
        n.put("role", "assistant");
        n.putNull("content");
        ArrayNode arr = n.putArray("tool_calls");
        for (LlmToolCall c : calls) {
            ObjectNode t = arr.addObject();
            t.put("id", c.id());
            t.put("type", "function");
            ObjectNode fn = t.putObject("function");
            fn.put("name", c.name());
            fn.put("arguments", c.arguments());
        }
        return new LlmResult(null, List.of(calls), n, 100, 10);
    }

    /** Tool messages (role = tool) of a message list, parsed. */
    public static List<JsonNode> toolMessages(List<JsonNode> messages) {
        List<JsonNode> out = new ArrayList<>();
        for (JsonNode m : messages) {
            if ("tool".equals(m.path("role").asText())) {
                try {
                    out.add(MAPPER.readTree(m.path("content").asText()));
                } catch (Exception e) {
                    throw new AssertionError(e);
                }
            }
        }
        return out;
    }
}