package pl.training.decisions;

import io.micrometer.context.ContextExecutorService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClientResponseException;
import pl.training.agents.router.TicketCategory;
import pl.training.model.PromptRequest;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

/**
 * Decision models: typed, probabilistic answers instead of generated text.
 * <p>
 * Much of what an application asks an LLM is not a request for text but for a decision - which
 * category, how urgent, is this a refund request. With a chat model that decision is text the
 * application parses, and the confidence is whatever number the model chose to write.
 * A decision model such as Jev (TypeSafe AI, System One) takes the state and a set of typed
 * questions and returns a probability distribution per question, so the threshold, the fallback
 * and the escalation path are ordinary code.
 * <p>
 * Both models implement the same {@link DecisionModel} - Spring AI's generic Model contract - so
 * the endpoints below switch between them with a path variable:
 * <ul>
 *   <li>{@code jev} - the hosted System One API, requires TYPESAFE_API_KEY</li>
 *   <li>{@code llm} - the same contract imitated with ChatClient and the OpenAI-compatible model</li>
 * </ul>
 */
@RestController
@RequestMapping("decisions")
public class DecisionsController {

    // below this probability of the winning label the decision goes to a human
    private static final double REVIEW_THRESHOLD = 0.67;

    private final Map<String, DecisionModel> models = new LinkedHashMap<>();
    private final boolean jevConfigured;

    public DecisionsController(JevDecisionModel jevDecisionModel,
                               ChatDecisionModel chatDecisionModel,
                               @Value("${typesafe.api-key:}") String typesafeApiKey) {
        models.put("jev", jevDecisionModel);
        models.put("llm", chatDecisionModel);
        this.jevConfigured = typesafeApiKey != null && !typesafeApiKey.isBlank();
    }

    /**
     * Any state, any questions. The body is a DecisionPrompt: {@code state} plus {@code questions}
     * keyed by id, each with a {@code type} of choice, score or noul.
     */
    @PostMapping("{model}")
    public Map<String, Object> decide(@PathVariable String model, @RequestBody DecisionPrompt prompt) {
        return run(model, prompt);
    }

    /**
     * The same DecisionPrompt through both models in parallel. Compare the latency, the output
     * tokens (free and close to zero for Jev, generated JSON for the LLM) and how peaked the
     * distributions are - a chat model asked for probabilities tends to round towards 0.9 / 0.1.
     */
    @PostMapping("compare")
    public Map<String, Object> compare(@RequestBody DecisionPrompt prompt) {
        var results = new LinkedHashMap<String, Object>();
        try (var executor = ContextExecutorService.wrap(Executors.newVirtualThreadPerTaskExecutor())) {
            var futures = new LinkedHashMap<String, Future<Map<String, Object>>>();
            models.keySet().forEach(name -> futures.put(name, executor.submit(() -> run(name, prompt))));
            futures.forEach((name, future) -> {
                try {
                    results.put(name, future.get(120, TimeUnit.SECONDS));
                }
                catch (Exception exception) {
                    results.put(name, Map.of("error", String.valueOf(exception.getMessage())));
                }
            });
        }
        return results;
    }

    /**
     * A support ticket decided in one call: three independent questions against the same state.
     * <p>
     * Compare it with the Router in pl.training.agents.router, which asks the chat model for the
     * category and for a "confidence" as fields of a generated object. Here the model supplies only
     * distributions; the policy - route, escalate, hand to a human - is deterministic code that can
     * be tested and changed without touching a prompt.
     */
    @PostMapping("triage")
    public Map<String, Object> triage(@RequestBody PromptRequest promptRequest,
                                      @RequestParam(defaultValue = "llm") String model) {
        var categories = new LinkedHashMap<String, String>();
        for (var category : TicketCategory.values()) {
            categories.put(category.name(), category.getDescription());
        }
        var questions = new LinkedHashMap<String, DecisionQuestion>();
        questions.put("category", DecisionQuestion.choice("Which team should handle this support ticket?", categories));
        questions.put("urgency", DecisionQuestion.score("How urgent is the ticket for the customer?", List.of(
                "No impact, the customer can wait",
                "Minor impact, a workaround exists",
                "The customer's work is blocked",
                "Outage or data loss affecting many users")));
        questions.put("churnRisk", new DecisionQuestion.Noul("The customer says or implies they will cancel or leave.",
                new DecisionQuestion.NoulCriteria("explicit or implied intent to cancel, switch provider or not renew",
                        "frustration without any intent to leave")));

        return run(model, new DecisionPrompt(promptRequest.userPromptText(), questions), response -> {
            var category = response.get("category", Decision.ChoiceDecision.class);
            var urgency = response.get("urgency", Decision.ScoreDecision.class);
            var churnRisk = response.get("churnRisk", Decision.NoulDecision.class);

            String action;
            if (category.probabilityOfChoice() < REVIEW_THRESHOLD) {
                action = "HUMAN_REVIEW";
            }
            else if (churnRisk.noul() >= 0.7) {
                action = "ESCALATE_TO_RETENTION";
            }
            else {
                action = "ROUTE_TO_" + category.choice();
            }
            var priority = urgency.score() >= 2.0 ? "HIGH" : urgency.score() >= 1.0 ? "NORMAL" : "LOW";

            var triage = new LinkedHashMap<String, Object>();
            triage.put("action", action);
            triage.put("priority", priority);
            triage.put("category", category.choice());
            triage.put("categoryProbability", category.probabilityOfChoice());
            triage.put("urgency", urgency.score());
            triage.put("churnRisk", churnRisk.noul());
            return Map.of("triage", triage);
        });
    }

    private Map<String, Object> run(String name, DecisionPrompt prompt) {
        return run(name, prompt, response -> Map.of());
    }

    private Map<String, Object> run(String name, DecisionPrompt prompt,
                                    Function<DecisionResponse, Map<String, Object>> policy) {
        var model = models.get(name);
        if (model == null) {
            return Map.of("error", "Unknown decision model '" + name + "', use one of " + models.keySet());
        }
        if (model instanceof JevDecisionModel && !jevConfigured) {
            return Map.of("error", "Jev is not configured. Set TYPESAFE_API_KEY and restart.");
        }
        var start = System.currentTimeMillis();
        try {
            var response = model.call(prompt);
            var usage = response.getMetadata().getUsage();
            var result = new LinkedHashMap<String, Object>();
            result.put("model", String.valueOf(response.getMetadata().getModel()));
            result.put("answers", response.answers());
            result.put("promptTokens", usage.getPromptTokens());
            result.put("completionTokens", usage.getCompletionTokens());
            result.put("durationMs", System.currentTimeMillis() - start);
            result.putAll(policy.apply(response));
            return result;
        }
        catch (RestClientResponseException exception) {
            return Map.of("error", exception.getStatusCode().toString(), "detail", exception.getResponseBodyAsString());
        }
    }

}
