package com.dmnkels.vacationplanner.integrations.llm;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.ollama.api.OllamaChatOptions;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Spring-AI-Adapter (#46): Schema und Grenzen mitschicken, Antwort als JSON-Objekt, Fehler und „aus“ ergeben leer. */
class SpringAiTextUnderstandingTest {

    static final ObjectMapper JSON = JsonMapper.builder().build();
    static final TextUnderstanding.Task TASK = new TextUnderstanding.Task("System", "Eingabe",
            JSON.readTree("{\"type\":\"object\",\"properties\":{\"a\":{\"type\":\"string\"}}}"), 100);

    static final class FakeChat implements ChatModel {
        final List<Prompt> prompts = new ArrayList<>();
        String answer;
        RuntimeException failure;

        @Override
        public ChatResponse call(Prompt prompt) {
            prompts.add(prompt);
            if (failure != null) {
                throw failure;
            }
            return new ChatResponse(List.of(new Generation(new AssistantMessage(answer))));
        }
    }

    static SpringAiTextUnderstanding llm(boolean enabled, FakeChat chat) {
        StaticListableBeanFactory beans = new StaticListableBeanFactory(Map.of("chat", chat));
        return new SpringAiTextUnderstanding(enabled, "qwen3.5:4b", 4096, beans.getBeanProvider(ChatModel.class), JSON);
    }

    @Test
    void schicktModellSchemaUndGrenzenUndLiestDieAntwort() {
        FakeChat chat = new FakeChat();
        chat.answer = "```json\n{\"a\":\"b\"}\n```";

        assertThat(llm(true, chat).structured(TASK)).hasValueSatisfying(n -> assertThat(n.path("a").asString()).isEqualTo("b"));

        Prompt sent = chat.prompts.get(0);
        OllamaChatOptions options = (OllamaChatOptions) sent.getOptions();
        assertThat(options.getModel()).isEqualTo("qwen3.5:4b");
        assertThat(options.getTemperature()).isZero();
        assertThat(options.getNumPredict()).isEqualTo(100);
        assertThat(options.getThinkOption().toJsonValue()).isEqualTo(false);
        assertThat(options.getFormat()).isInstanceOf(Map.class);
        assertThat(sent.getSystemMessage().getText()).isEqualTo("System");
        assertThat(sent.getUserMessage().getText()).isEqualTo("Eingabe");
    }

    @Test
    void ausgeschaltetFehlerOderKeinObjektErgibtLeer() {
        FakeChat chat = new FakeChat();
        assertThat(llm(false, chat).available()).isFalse();
        assertThat(llm(false, chat).structured(TASK)).isEmpty();
        assertThat(chat.prompts).isEmpty();

        chat.answer = "[1,2]";
        assertThat(llm(true, chat).structured(TASK)).isEmpty();

        chat.failure = new IllegalStateException("Verbindung abgelehnt");
        assertThat(llm(true, chat).available()).isTrue();
        assertThat(llm(true, chat).structured(TASK)).isEmpty();
    }

    @Test
    void structuredOrFailMeldetNichtErreichbarAberLeereAntwortBleibtLeer() {
        FakeChat chat = new FakeChat();
        chat.failure = new IllegalStateException("Read timed out");
        assertThatThrownBy(() -> llm(true, chat).structuredOrFail(TASK))
                .isInstanceOf(com.dmnkels.vacationplanner.integrations.llm.LlmUnavailableException.class);

        chat.failure = null;
        chat.answer = "[1,2]"; // geantwortet, aber kein Objekt: kein Ausfall
        assertThat(llm(true, chat).structuredOrFail(TASK)).isEmpty();
    }
}
