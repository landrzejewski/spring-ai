package pl.training.decisions;

import org.springframework.ai.model.ModelOptions;
import org.springframework.ai.model.ModelRequest;

import java.util.Map;

/**
 * The ModelRequest of a {@link DecisionModel} - the counterpart of Prompt for a ChatModel.
 * The state is what the questions are about: free text, or a structured object such as the
 * current program state. All questions are answered independently against the same state.
 *
 * @param state     the content the questions refer to (a string, a map or a list)
 * @param questions the questions keyed by an id the answers will carry
 * @param options   the model options, may be null
 */
public record DecisionPrompt(Object state, Map<String, DecisionQuestion> questions, DecisionOptions options)
        implements ModelRequest<Map<String, DecisionQuestion>> {

    public DecisionPrompt(Object state, Map<String, DecisionQuestion> questions) {
        this(state, questions, null);
    }

    @Override
    public Map<String, DecisionQuestion> getInstructions() {
        return questions;
    }

    @Override
    public ModelOptions getOptions() {
        return options;
    }

    /**
     * The portable options of a decision model; like ChatOptions, a provider implementation would
     * extend them with its own settings.
     *
     * @param model the model name, e.g. jev-latest; null means the implementation's default
     */
    public record DecisionOptions(String model) implements ModelOptions {
    }

}
