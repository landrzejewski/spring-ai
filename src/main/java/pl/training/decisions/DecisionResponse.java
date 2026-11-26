package pl.training.decisions;

import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.model.AbstractResponseMetadata;
import org.springframework.ai.model.ModelResponse;
import org.springframework.ai.model.ModelResult;
import org.springframework.ai.model.ResponseMetadata;
import org.springframework.ai.model.ResultMetadata;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The ModelResponse of a {@link DecisionModel}: one result per question plus response metadata,
 * the same split as ChatResponse with its Generations and ChatResponseMetadata. Usage reuses the
 * portable Usage type of the chat API, so token accounting looks the same for both model kinds.
 */
public class DecisionResponse implements ModelResponse<DecisionResponse.DecisionResult> {

    private final List<DecisionResult> results;
    private final Metadata metadata;

    public DecisionResponse(Map<String, Decision> answers, Metadata metadata) {
        this.results = answers.entrySet().stream()
                .map(entry -> new DecisionResult(entry.getKey(), entry.getValue()))
                .toList();
        this.metadata = metadata;
    }

    @Override
    public DecisionResult getResult() {
        return results.getFirst();
    }

    @Override
    public List<DecisionResult> getResults() {
        return results;
    }

    @Override
    public Metadata getMetadata() {
        return metadata;
    }

    /**
     * The answer to one question, already typed.
     */
    public <T extends Decision> T get(String questionId, Class<T> type) {
        return results.stream()
                .filter(result -> result.id().equals(questionId))
                .map(result -> type.cast(result.getOutput()))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("No answer for question " + questionId));
    }

    public Map<String, Decision> answers() {
        var answers = new LinkedHashMap<String, Decision>();
        results.forEach(result -> answers.put(result.id(), result.getOutput()));
        return answers;
    }

    /**
     * The ModelResult - the counterpart of a Generation.
     */
    public record DecisionResult(String id, Decision output) implements ModelResult<Decision> {

        @Override
        public Decision getOutput() {
            return output;
        }

        @Override
        public ResultMetadata getMetadata() {
            return new ResultMetadata() {
            };
        }

    }

    /**
     * Extending AbstractResponseMetadata gives the generic key/value view of ResponseMetadata for
     * free; the typed getters cover what every caller needs.
     */
    public static class Metadata extends AbstractResponseMetadata implements ResponseMetadata {

        private final String model;
        private final Usage usage;

        public Metadata(String model, Usage usage) {
            this.model = model;
            this.usage = usage;
            if (model != null) {
                map.put("model", model);
            }
            if (usage != null) {
                map.put("usage", usage);
            }
        }

        public String getModel() {
            return model;
        }

        public Usage getUsage() {
            return usage;
        }

    }

}
