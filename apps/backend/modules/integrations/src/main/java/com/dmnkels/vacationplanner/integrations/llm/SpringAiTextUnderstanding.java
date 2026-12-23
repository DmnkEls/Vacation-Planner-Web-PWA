package com.dmnkels.vacationplanner.integrations.llm;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.ollama.api.OllamaChatOptions;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import java.util.List;
import java.util.Optional;

/**
 * {@link TextUnderstanding} über Spring AI (#46): {@link ChatModel} mit JSON-Schema als Ausgabeformat, Temperatur 0.
 * Heute Ollama mit qwen3.5:4b; Modell über {@code app.llm.model}, Anbieter über Spring AI tauschbar – die Fachlogik
 * kennt nur {@link TextUnderstanding}.
 */
@Component
public class SpringAiTextUnderstanding implements TextUnderstanding {

    private static final Logger log = LoggerFactory.getLogger(SpringAiTextUnderstanding.class);
    /** Standard-Kontext in Token, wenn app.llm.context nicht gesetzt ist. */
    static final int DEFAULT_CONTEXT = 4096;

    private final int context;

    private final boolean enabled;
    private final String model;
    private final ObjectProvider<ChatModel> chat;
    private final ObjectMapper json;

    @Autowired
    public SpringAiTextUnderstanding(@Value("${app.llm.enabled:false}") boolean enabled,
                                     @Value("${app.llm.model:qwen3.5:4b}") String model,
                                     @Value("${app.llm.context:4096}") int context,
                                     ObjectProvider<ChatModel> chat, ObjectMapper json) {
        this.enabled = enabled;
        this.model = model;
        this.context = context > 0 ? context : DEFAULT_CONTEXT;
        this.chat = chat;
        this.json = json;
    }

    @Override
    public boolean available() {
        return enabled && chat.getIfAvailable() != null;
    }

    @Override
    public Optional<JsonNode> structured(Task task) {
        return run(task, false);
    }

    @Override
    public Optional<JsonNode> structuredOrFail(Task task) {
        return run(task, true);
    }

    private Optional<JsonNode> run(Task task, boolean failLoudly) {
        ChatModel chatModel = enabled ? chat.getIfAvailable() : null;
        if (chatModel == null) {
            return Optional.empty();
        }
        OllamaChatOptions options = OllamaChatOptions.builder()
                .model(model)
                .temperature(0.0)
                .numPredict(task.maxTokens())
                .numCtx(context)
                .keepAlive("5m")
                // Modelle wie qwen3.5 denken sonst erst laut nach und verbrauchen damit numPredict: Die Antwort bliebe leer.
                .disableThinking()
                .outputSchema(json.writeValueAsString(task.schema()))
                .build();
        try {
            ChatResponse response;
            try {
                response = chatModel.call(new Prompt(
                        List.of(new SystemMessage(task.system()), new UserMessage(task.prompt())), options));
                com.dmnkels.vacationplanner.integrations.Outages.ok("Sprachmodell (Ollama)");
            } catch (RuntimeException e) {
                com.dmnkels.vacationplanner.integrations.Outages.failed("Sprachmodell (Ollama)", e);
                if (failLoudly) {
                    throw new LlmUnavailableException("Sprachmodell hat nicht geantwortet: " + e.getMessage(), e);
                }
                throw e;
            }
            String content = response == null || response.getResult() == null ? null : response.getResult().getOutput().getText();
            if (content == null || content.isBlank()) {
                return Optional.empty();
            }
            JsonNode answer = json.readTree(stripFence(content));
            if (!(answer instanceof ObjectNode)) {
                log.warn("[llm] Antwort ist kein JSON-Objekt");
                return Optional.empty();
            }
            return Optional.of(answer);
        } catch (LlmUnavailableException e) {
            throw e;
        } catch (RuntimeException e) {
            log.warn("[llm] Anfrage fehlgeschlagen: {}", e.getMessage());
            return Optional.empty();
        }
    }

    /** Manche Modelle setzen trotz Schema einen Code-Zaun um das JSON. */
    static String stripFence(String text) {
        String t = text.trim();
        if (t.startsWith("```")) {
            int first = t.indexOf('\n');
            int last = t.lastIndexOf("```");
            if (first > 0 && last > first) {
                return t.substring(first + 1, last).trim();
            }
        }
        return t;
    }
}
