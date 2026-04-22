package com.fundadvisor.integration.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fundadvisor.config.AppProperties;
import com.openai.client.OpenAIClient;
import com.openai.client.okhttp.OpenAIOkHttpClient;
import com.openai.core.http.StreamResponse;
import com.openai.models.chat.completions.ChatCompletion;
import com.openai.models.chat.completions.ChatCompletionChunk;
import com.openai.models.chat.completions.ChatCompletionCreateParams;
import com.openai.models.chat.completions.ChatCompletionMessageParam;
import com.openai.models.chat.completions.ChatCompletionUserMessageParam;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;

import java.time.Duration;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

@Service
public class LlmService {
    public interface LlmStreamListener {
        void onVisibleText(String textDelta);

        void onRetry(int attempt, int maxAttempts, String message);
    }

    private static final Logger log = LoggerFactory.getLogger(LlmService.class);
    private static final int OPENAI_MAX_TOKENS = 1800;
    private static final int OPENAI_MAX_ATTEMPTS = 2;

    private final AppProperties appProperties;
    private final ObjectMapper objectMapper;
    private final WebClient webClient;

    public LlmService(AppProperties appProperties, ObjectMapper objectMapper) {
        this.appProperties = appProperties;
        this.objectMapper = objectMapper;
        this.webClient = WebClient.builder()
                .codecs(c -> c.defaultCodecs().maxInMemorySize(2 * 1024 * 1024))
                .build();
    }

    /**
     * 调用LLM生成JSON格式建议
     */
    public Map<String, Object> generateJson(String prompt) {
        return generateJson(prompt, null);
    }

    public Map<String, Object> generateJson(String prompt, LlmStreamListener listener) {
        String provider = appProperties.getLlmProvider() == null ? "openai" : appProperties.getLlmProvider().toLowerCase();

        String responseText;
        if ("anthropic".equals(provider) && isNotEmpty(appProperties.getAnthropicApiKey())) {
            responseText = callAnthropic(prompt);
            if (listener != null && isNotEmpty(responseText)) {
                safeNotifyVisibleText(listener, responseText);
            }
        } else if (isNotEmpty(appProperties.getOpenaiApiKey())) {
            responseText = callOpenai(prompt, listener);
        } else {
            throw new RuntimeException("No LLM API configured");
        }

        return parseJson(responseText);
    }

    private String callOpenai(String prompt, LlmStreamListener listener) {
        String baseUrl = appProperties.getOpenaiBaseUrl();
        if (baseUrl == null || baseUrl.trim().isEmpty()) {
            baseUrl = "https://api.openai.com";
        }
        if (baseUrl.endsWith("/")) {
            baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
        }
        String model = appProperties.getOpenaiModel();
        if (model == null || model.trim().isEmpty()) {
            model = "gpt-5";
        }

        int promptChars = prompt == null ? 0 : prompt.length();
        Exception lastException = null;

        for (int attempt = 1; attempt <= OPENAI_MAX_ATTEMPTS; attempt++) {
            long startedAt = System.currentTimeMillis();
            try {
                log.info("Calling OpenAI-compatible API: model={}, attempt={}, promptChars={}, url={}",
                        model, attempt, promptChars, baseUrl);

                OpenAIClient client = OpenAIOkHttpClient.builder()
                        .apiKey(appProperties.getOpenaiApiKey())
                        .baseUrl(baseUrl + "/v1")
                        .build();

                ChatCompletionCreateParams.Builder paramsBuilder = ChatCompletionCreateParams.builder()
                        .model(model)
                        .addMessage(ChatCompletionMessageParam.ofUser(
                                ChatCompletionUserMessageParam.builder()
                                        .content(prompt)
                                        .build()))
                        .temperature(0.3)
                        .maxTokens(OPENAI_MAX_TOKENS);

                String fullContent;
                if (listener != null) {
                    StringBuilder contentCollector = new StringBuilder();
                    try (StreamResponse<ChatCompletionChunk> streamResp = client.chat().completions().createStreaming(paramsBuilder.build())) {
                        streamResp.stream().forEach(chunk -> {
                            if (chunk.choices() != null && !chunk.choices().isEmpty()) {
                                ChatCompletionChunk.Choice choice = chunk.choices().get(0);
                                String delta = choice.delta().content().orElse(null);
                                if (isNotEmpty(delta)) {
                                    contentCollector.append(delta);
                                    safeNotifyVisibleText(listener, delta);
                                }
                            }
                        });
                    }
                    fullContent = contentCollector.toString();
                } else {
                    ChatCompletion completion = client.chat().completions().create(paramsBuilder.build());
                    fullContent = completion.choices().get(0).message().content().orElse("");
                    if (isNotEmpty(fullContent)) {
                        safeNotifyVisibleText(listener, fullContent);
                    }
                }

                long durationMs = System.currentTimeMillis() - startedAt;
                log.info("OpenAI-compatible API succeeded: model={}, attempt={}, durationMs={}, responseChars={}",
                        model, attempt, durationMs, fullContent.length());
                if (fullContent.isEmpty()) {
                    throw new RuntimeException("LLM returned empty response (provider returned no text content; proxy may be incompatible or upstream returned null content)");
                }
                return fullContent;
            } catch (Exception e) {
                lastException = e;
                long durationMs = System.currentTimeMillis() - startedAt;

                log.warn("OpenAI-compatible API failed: model={}, attempt={}, durationMs={}, type={}, message={}",
                        model,
                        attempt,
                        durationMs,
                        e.getClass().getSimpleName(),
                        summarizeForLog(e.getMessage()));
                boolean retryable = isRetryableStatus(e);
                if (!retryable || attempt >= OPENAI_MAX_ATTEMPTS) {
                    throw buildOpenaiFailure(lastException);
                }
                safeNotifyRetry(listener, attempt + 1, OPENAI_MAX_ATTEMPTS, "模型服务波动，正在重试");
            }
        }
        throw buildOpenaiFailure(lastException);
    }

    private boolean isRetryableStatus(Exception exception) {
        if (exception == null) {
            return false;
        }
        String message = exception.getMessage() != null ? exception.getMessage() : "";
        // 对于SDK调用，简单判断5xx关键字或网络问题进行重试
        return message.contains("502") || message.contains("504") || message.contains("timeout")
                || message.contains("connect") || message.contains("unreachable");
    }

    private RuntimeException buildOpenaiFailure(Exception exception) {
        if (exception instanceof RuntimeException) {
            return (RuntimeException) exception;
        }
        String message = exception == null || exception.getMessage() == null || exception.getMessage().trim().isEmpty()
                ? "OpenAI API call failed"
                : "OpenAI API call failed: " + exception.getMessage();
        return new RuntimeException(message, exception);
    }

    private String summarizeForLog(String value) {
        String text = safeTrim(value).replaceAll("\\s+", " ");
        if (text.length() > 240) {
            return text.substring(0, 240) + "...";
        }
        return text;
    }

    private String safeTrim(String value) {
        return value == null ? "" : value.trim();
    }

    private void safeNotifyVisibleText(LlmStreamListener listener, String textDelta) {
        if (listener == null || !isNotEmpty(textDelta)) {
            return;
        }
        try {
            listener.onVisibleText(textDelta);
        } catch (Exception callbackException) {
            log.warn("Ignored LLM stream listener error while handling visible text: {}",
                    summarizeForLog(callbackException.getMessage()));
        }
    }

    private void safeNotifyRetry(LlmStreamListener listener, int attempt, int maxAttempts, String message) {
        if (listener == null) {
            return;
        }
        try {
            listener.onRetry(attempt, maxAttempts, message);
        } catch (Exception callbackException) {
            log.warn("Ignored LLM stream listener error while handling retry notice: {}",
                    summarizeForLog(callbackException.getMessage()));
        }
    }

    private String callAnthropic(String prompt) {
        String url = "https://api.anthropic.com/v1/messages";

        Map<String, Object> message = new LinkedHashMap<String, Object>();
        message.put("role", "user");
        message.put("content", prompt);

        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("model", "claude-sonnet-4-6");
        body.put("max_tokens", 1800);
        body.put("temperature", 0.3);
        body.put("messages", Collections.singletonList(message));

        try {
            String requestJson = objectMapper.writeValueAsString(body);
            String responseBody = webClient.post()
                    .uri(url)
                    .header("x-api-key", appProperties.getAnthropicApiKey())
                    .header("anthropic-version", "2023-06-01")
                    .header("User-Agent", "Mozilla/5.0")
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(requestJson)
                    .retrieve().bodyToMono(String.class)
                    .block(Duration.ofSeconds(appProperties.getLlmTimeoutSeconds()));

            JsonNode root = objectMapper.readTree(responseBody);
            JsonNode content = root.path("content");
            if (content.isArray()) {
                StringBuilder sb = new StringBuilder();
                for (JsonNode block : content) {
                    if ("text".equals(block.path("type").asText(""))) {
                        sb.append(block.path("text").asText(""));
                    }
                }
                return sb.toString();
            }
            return root.toString();
        } catch (Exception e) {
            throw new RuntimeException("Anthropic API call failed: " + e.getMessage(), e);
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> parseJson(String text) {
        if (text == null || text.trim().isEmpty()) {
            throw new RuntimeException("LLM returned empty response");
        }
        String cleaned = text.trim();
        if (cleaned.startsWith("```json")) {
            cleaned = cleaned.substring(7);
        } else if (cleaned.startsWith("```")) {
            cleaned = cleaned.substring(3);
        }
        if (cleaned.endsWith("```")) {
            cleaned = cleaned.substring(0, cleaned.length() - 3);
        }
        cleaned = cleaned.trim();

        try {
            return objectMapper.readValue(cleaned, Map.class);
        } catch (Exception e) {
            throw new RuntimeException("Failed to parse LLM JSON response: " + e.getMessage(), e);
        }
    }

    private boolean isNotEmpty(String value) {
        return value != null && !value.trim().isEmpty();
    }
}
