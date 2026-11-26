package pl.training.decisions;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.web.client.RestClient;

import java.util.Map;

/**
 * DecisionModel backed by Jev, the first System One model from TypeSafe AI
 * (https://docs.typesafe.ai). Spring AI has no module for it - the API is not OpenAI-compatible,
 * it does not take messages and returns no text - so this class is the whole integration, written
 * the way a Spring AI provider module is written: the provider's wire format stays inside, and
 * callers see only DecisionPrompt and DecisionResponse.
 * <p>
 * Jev is trained to return calibrated distributions directly, which is where its latency and
 * price come from: there are no output tokens to generate. Choice and score answers arrive with
 * the probabilities and the confidence already computed by the service.
 */
public class JevDecisionModel implements DecisionModel {

    private final RestClient restClient;
    private final String defaultModel;

    public JevDecisionModel(RestClient restClient, String defaultModel) {
        this.restClient = restClient;
        this.defaultModel = defaultModel;
    }

    @Override
    public DecisionResponse call(DecisionPrompt prompt) {
        var model = prompt.options() != null && prompt.options().model() != null ? prompt.options().model() : defaultModel;
        var response = restClient.post()
                .uri("/v1/systemone")
                .body(new SystemOneRequest(model, prompt.state(), prompt.questions()))
                .retrieve()
                .body(SystemOneResponse.class);
        if (response == null) {
            throw new IllegalStateException("Empty response from the System One API");
        }
        // the portable Usage keeps the provider's own object as nativeUsage
        var usage = new DefaultUsage(response.usage().inputTokens(), response.usage().outputTokens(),
                response.usage().inputTokens() + response.usage().outputTokens(), response.usage());
        return new DecisionResponse(response.answers(), new DecisionResponse.Metadata(response.model(), usage));
    }

    record SystemOneRequest(String model, Object state, Map<String, DecisionQuestion> questions) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record SystemOneResponse(String model, Map<String, Decision> answers, SystemOneUsage usage) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record SystemOneUsage(@JsonProperty("input_tokens") int inputTokens,
                          @JsonProperty("output_tokens") int outputTokens) {
    }

}
