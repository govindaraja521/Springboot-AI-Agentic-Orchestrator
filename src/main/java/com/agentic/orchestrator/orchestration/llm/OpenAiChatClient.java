package com.agentic.orchestrator.orchestration.llm;

import com.agentic.orchestrator.config.OpenAiProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;

/** OpenAI chat completions through the shared WebClient. */
@Component
public class OpenAiChatClient implements LlmClient {

    private static final Logger log = LoggerFactory.getLogger(OpenAiChatClient.class);

    private final WebClient webClient;
    private final OpenAiProperties props;
    private final ObjectMapper mapper;

    public OpenAiChatClient(WebClient openAiWebClient, OpenAiProperties props, ObjectMapper mapper) {
        this.webClient = openAiWebClient;
        this.props = props;
        this.mapper = mapper;
    }

    @Override
    public LlmResult chat(List<JsonNode> messages, JsonNode tools) {
        ObjectNode body = body(messages, tools, false);
        try {
            JsonNode resp = webClient.post().uri("/chat/completions").bodyValue(body)
                    .retrieve().bodyToMono(JsonNode.class)
                    .block(Duration.ofSeconds(props.getTimeoutSeconds()));
            if (resp == null) throw new LlmUnavailableException("Empty response from the LLM");
            JsonNode msg = resp.path("choices").path(0).path("message");
            String content = msg.path("content").isNull() ? null : msg.path("content").asText(null);
            List<LlmToolCall> calls = new ArrayList<>();
            for (JsonNode tc : msg.path("tool_calls")) {
                calls.add(new LlmToolCall(tc.path("id").asText(), tc.path("function").path("name").asText(),
                        tc.path("function").path("arguments").asText("{}")));
            }
            JsonNode usage = resp.path("usage");
            return result(content, calls, usage.path("prompt_tokens").asInt(0), usage.path("completion_tokens").asInt(0));
        } catch (WebClientResponseException e) {
            log.warn("LLM HTTP error {}: {}", e.getStatusCode(), abbreviate(e.getResponseBodyAsString()));
            throw new LlmUnavailableException("LLM returned HTTP " + e.getStatusCode().value(), e);
        } catch (LlmUnavailableException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new LlmUnavailableException("LLM call failed: " + e.getClass().getSimpleName(), e);
        }
    }

    @Override
    public LlmResult chatStream(List<JsonNode> messages, JsonNode tools, Consumer<String> onToken) {
        ObjectNode body = body(messages, tools, true);
        StringBuilder text = new StringBuilder();
        Map<Integer, String[]> calls = new TreeMap<>();   // index -> [id, name, arguments]
        int[] usage = new int[2];
        try {
            webClient.post().uri("/chat/completions").accept(MediaType.TEXT_EVENT_STREAM).bodyValue(body)
                    .retrieve().bodyToFlux(new ParameterizedTypeReference<ServerSentEvent<String>>() {})
                    .timeout(Duration.ofSeconds(props.getTimeoutSeconds()))
                    .doOnNext(ev -> {
                        String data = ev.data();
                        if (data == null || data.isBlank() || "[DONE]".equals(data.trim())) return;
                        try {
                            JsonNode chunk = mapper.readTree(data);
                            JsonNode u = chunk.path("usage");
                            if (u.isObject()) {
                                usage[0] = u.path("prompt_tokens").asInt(usage[0]);
                                usage[1] = u.path("completion_tokens").asInt(usage[1]);
                            }
                            JsonNode delta = chunk.path("choices").path(0).path("delta");
                            String piece = delta.path("content").isNull() ? null : delta.path("content").asText(null);
                            if (piece != null && !piece.isEmpty()) {
                                text.append(piece);
                                onToken.accept(piece);
                            }
                            for (JsonNode tc : delta.path("tool_calls")) {
                                String[] acc = calls.computeIfAbsent(tc.path("index").asInt(0), i -> new String[]{"", "", ""});
                                if (tc.hasNonNull("id")) acc[0] = tc.get("id").asText();
                                JsonNode fn = tc.path("function");
                                if (fn.hasNonNull("name")) acc[1] += fn.get("name").asText();
                                if (fn.hasNonNull("arguments")) acc[2] += fn.get("arguments").asText();
                            }
                        } catch (Exception ex) {
                            log.debug("Skipping unreadable stream chunk: {}", ex.getMessage());
                        }
                    })
                    .blockLast(Duration.ofSeconds(props.getTimeoutSeconds() + 5L));
        } catch (WebClientResponseException e) {
            log.warn("LLM HTTP error {}: {}", e.getStatusCode(), abbreviate(e.getResponseBodyAsString()));
            throw new LlmUnavailableException("LLM returned HTTP " + e.getStatusCode().value(), e);
        } catch (RuntimeException e) {
            throw new LlmUnavailableException("LLM stream failed: " + e.getClass().getSimpleName(), e);
        }
        List<LlmToolCall> list = new ArrayList<>();
        calls.values().forEach(a -> list.add(new LlmToolCall(a[0], a[1], a[2].isBlank() ? "{}" : a[2])));
        return result(text.length() == 0 ? null : text.toString(), list, usage[0], usage[1]);
    }

    private LlmResult result(String content, List<LlmToolCall> calls, int promptTokens, int completionTokens) {
        ObjectNode assistant = mapper.createObjectNode();
        assistant.put("role", "assistant");
        if (content == null) assistant.putNull("content"); else assistant.put("content", content);
        if (!calls.isEmpty()) {
            ArrayNode arr = assistant.putArray("tool_calls");
            for (LlmToolCall c : calls) {
                ObjectNode n = arr.addObject();
                n.put("id", c.id());
                n.put("type", "function");
                ObjectNode fn = n.putObject("function");
                fn.put("name", c.name());
                fn.put("arguments", c.arguments());
            }
        }
        return new LlmResult(content, calls, assistant, promptTokens, completionTokens);
    }

    private ObjectNode body(List<JsonNode> messages, JsonNode tools, boolean stream) {
        if (props.getApiKey() == null || props.getApiKey().isBlank()) {
            throw new LlmUnavailableException("OpenAI API key is not configured (set OPEN_AI_PASS_KEY)");
        }
        ObjectNode body = mapper.createObjectNode();
        body.put("model", props.getModel());
        body.put("temperature", 0.1);
        body.put("max_tokens", props.getMaxTokens());
        ArrayNode msgs = body.putArray("messages");
        messages.forEach(msgs::add);
        if (tools != null && tools.size() > 0) {
            body.set("tools", tools);
            body.put("tool_choice", "auto");
        }
        if (stream) {
            body.put("stream", true);
            body.putObject("stream_options").put("include_usage", true);
        }
        return body;
    }

    private static String abbreviate(String s) {
        return s == null ? "" : s.length() > 300 ? s.substring(0, 300) : s;
    }
}