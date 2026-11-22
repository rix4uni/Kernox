package com.kernox.ai;

import com.kernox.config.ConfigStore;
import com.kernox.config.Settings;
import com.kernox.util.Json;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Talks to several AI providers - Claude uses Anthropic's Messages API, the rest use the
 * OpenAI-compatible Chat Completions API. Bring your own key. Blocking; call {@link #ask} off the EDT.
 */
public class AiClient {

    /** An AI backend. {@code anthropic}=Messages API, {@code openai}=Chat Completions API. */
    public enum Provider {
        CLAUDE("Claude (Anthropic)", "anthropic", "https://api.anthropic.com/v1/messages", "claude-sonnet-5-5", true),
        OPENAI("OpenAI", "openai", "https://api.openai.com/v1/chat/completions", "gpt-4o", true),
        DEEPSEEK("DeepSeek", "openai", "https://api.deepseek.com/chat/completions", "deepseek-chat", true),
        OPENROUTER("OpenRouter", "openai", "https://openrouter.ai/api/v1/chat/completions", "openai/gpt-4o-mini", true),
        OLLAMA("Ollama (local)", "openai", "http://localhost:11434/v1/chat/completions", "llama3.1", false),
        CUSTOM("Custom (OpenAI-compatible)", "openai", "", "", true);

        public final String label, kind, endpoint, defaultModel;
        public final boolean needsKey;
        Provider(String label, String kind, String endpoint, String defaultModel, boolean needsKey) {
            this.label = label; this.kind = kind; this.endpoint = endpoint; this.defaultModel = defaultModel; this.needsKey = needsKey;
        }
        @Override public String toString() { return label; }
    }

    private final ConfigStore store;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();

    public AiClient(ConfigStore store) { this.store = store; }

    public Provider provider() {
        try { return Provider.valueOf(store.settings().aiProvider); }
        catch (Exception e) { return Provider.CLAUDE; }
    }

    private String key() {
        String k = store.settings().aiKeys.get(provider().name());
        return k == null ? "" : k.trim();
    }

    /** True when the assistant is enabled and the current provider is usable. */
    public boolean ready() {
        Settings s = store.settings();
        if (!s.aiEnabled) return false;
        Provider p = provider();
        return !p.needsKey || !key().isBlank();
    }

    public String ask(String system, String userMessage) throws Exception {
        Provider p = provider();
        if (p.needsKey && key().isBlank())
            throw new IllegalStateException("No API key set for " + p.label + " - click \"Settings\" in the AI box.");

        String endpoint = p == Provider.CUSTOM ? store.settings().aiBaseUrl.trim() : p.endpoint;
        if (endpoint.isBlank()) throw new IllegalStateException("No endpoint URL set for the Custom provider.");
        String model = store.settings().aiModel;
        if (model == null || model.isBlank()) model = p.defaultModel;

        String bodyJson = "anthropic".equals(p.kind) ? anthropicBody(model, system, userMessage)
                                                      : openAiBody(model, system, userMessage);

        HttpRequest.Builder req = HttpRequest.newBuilder(URI.create(endpoint))
                .timeout(Duration.ofSeconds(120))
                .header("content-type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(bodyJson));
        if ("anthropic".equals(p.kind)) {
            req.header("x-api-key", key()).header("anthropic-version", "2023-06-01");
        } else if (!key().isBlank()) {
            req.header("authorization", "Bearer " + key());
        }

        HttpResponse<String> resp = http.send(req.build(), HttpResponse.BodyHandlers.ofString());
        Map<String, Object> json;
        try { json = Json.parseObject(resp.body()); }
        catch (Exception e) { throw new RuntimeException("Unexpected reply (HTTP " + resp.statusCode() + "): " + trim(resp.body())); }

        if (resp.statusCode() / 100 != 2) {
            Map<String, Object> err = Json.obj(json, "error");
            String msg = err != null ? Json.str(err, "message", resp.body()) : resp.body();
            throw new RuntimeException(p.label + " error (HTTP " + resp.statusCode() + "): " + trim(msg));
        }
        String text = "anthropic".equals(p.kind) ? readAnthropic(json) : readOpenAi(json);
        if (text == null || text.isBlank()) throw new RuntimeException("Empty response from " + p.label + ".");
        return text;
    }

    // ---- request bodies ----

    private static String anthropicBody(String model, String system, String user) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        body.put("max_tokens", 2000);
        if (system != null && !system.isBlank()) body.put("system", system);
        body.put("messages", List.of(msg("user", user)));
        return Json.write(body);
    }

    private static String openAiBody(String model, String system, String user) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        body.put("max_tokens", 2000);
        List<Object> messages = new ArrayList<>();
        if (system != null && !system.isBlank()) messages.add(msg("system", system));
        messages.add(msg("user", user));
        body.put("messages", messages);
        return Json.write(body);
    }

    private static Map<String, Object> msg(String role, String content) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("role", role);
        m.put("content", content);
        return m;
    }

    // ---- response readers ----

    private static String readAnthropic(Map<String, Object> json) {
        List<Object> content = Json.list(json, "content");
        StringBuilder sb = new StringBuilder();
        if (content != null) for (Object o : content) {
            if (o instanceof Map) {
                @SuppressWarnings("unchecked") Map<String, Object> b = (Map<String, Object>) o;
                if ("text".equals(Json.str(b, "type", ""))) sb.append(Json.str(b, "text", ""));
            }
        }
        return sb.toString();
    }

    @SuppressWarnings("unchecked")
    private static String readOpenAi(Map<String, Object> json) {
        List<Object> choices = Json.list(json, "choices");
        if (choices == null || choices.isEmpty() || !(choices.get(0) instanceof Map)) return "";
        Map<String, Object> first = (Map<String, Object>) choices.get(0);
        Map<String, Object> message = Json.obj(first, "message");
        return message == null ? "" : Json.str(message, "content", "");
    }

    private static String trim(String s) {
        if (s == null) return "";
        s = s.strip();
        return s.length() > 400 ? s.substring(0, 400) + "..." : s;
    }
}
