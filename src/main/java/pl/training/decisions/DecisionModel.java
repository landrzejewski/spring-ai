package pl.training.decisions;

import org.springframework.ai.model.Model;

/**
 * A decision model in the shape of every other Spring AI model type. ChatModel, EmbeddingModel,
 * ImageModel and ModerationModel all specialise the same generic contract,
 * {@code Model<ModelRequest, ModelResponse>}, and a model type Spring AI does not ship can be
 * added the same way: a request carrying the instructions and the options, a response carrying
 * the results and the metadata.
 * <p>
 * A decision model is the opposite of a chat model. A ChatModel generates text, and structured
 * output is a contract the application imposes on it afterwards; a decision model returns a
 * probability distribution over labels declared up front, so there is no text to parse and the
 * calibration of the answer is part of the result. Jev from TypeSafe AI is such a model; the
 * ChatClient-based implementation imitates the same contract on top of an ordinary LLM.
 */
public interface DecisionModel extends Model<DecisionPrompt, DecisionResponse> {

    @Override
    DecisionResponse call(DecisionPrompt prompt);

}
