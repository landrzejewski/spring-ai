package pl.training.decisions;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

/**
 * A typed, probabilistic answer to one {@link DecisionQuestion}. The full distribution comes
 * back, not just the winner, so the application - not the model - decides what is certain
 * enough to act on.
 * <p>
 * Confidence is a statistic of the distribution itself, computed with the formulas documented
 * for the System One API: for a choice it measures how far the top probability is above uniform,
 * for a score how concentrated the mass is around the most likely level. A model that only
 * verbalizes probabilities gets its confidence from the same formulas, which keeps the two
 * implementations of {@link DecisionModel} comparable.
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.EXISTING_PROPERTY, property = "type")
@JsonSubTypes({
        @JsonSubTypes.Type(value = Decision.ChoiceDecision.class, name = "choice"),
        @JsonSubTypes.Type(value = Decision.ScoreDecision.class, name = "score"),
        @JsonSubTypes.Type(value = Decision.NoulDecision.class, name = "noul")
})
@JsonIgnoreProperties(ignoreUnknown = true)
public sealed interface Decision {

    @JsonProperty("type")
    default String type() {
        return switch (this) {
            case ChoiceDecision ignored -> "choice";
            case ScoreDecision ignored -> "score";
            case NoulDecision ignored -> "noul";
        };
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ChoiceDecision(String choice, double confidence, Map<String, Double> probabilities) implements Decision {

        /**
         * The probability of the chosen label - the value to threshold on. Confidence ignores how
         * the remaining mass is spread, the probability of the winner does not.
         */
        public double probabilityOfChoice() {
            return probabilities.getOrDefault(choice, 0.0);
        }

        static ChoiceDecision of(Map<String, Double> probabilities) {
            var normalized = normalize(probabilities);
            var top = normalized.entrySet().stream().max(Map.Entry.comparingByValue()).orElseThrow();
            var uniform = 1.0 / normalized.size();
            var confidence = normalized.size() < 2 ? 1.0 : (top.getValue() - uniform) / (1 - uniform);
            return new ChoiceDecision(top.getKey(), clamp(confidence), normalized);
        }

    }

    /**
     * The score is the probability-weighted average of the levels, so it can be fractional:
     * 1.7 means "between level 1 and 2, closer to 2".
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record ScoreDecision(double score, double confidence, Map<String, String> legend,
                         Map<String, Double> probabilities) implements Decision {

        static ScoreDecision of(List<String> criteria, Map<String, Double> probabilities) {
            var normalized = normalize(probabilities);
            var levels = criteria.size();
            var p = IntStream.range(0, levels).mapToDouble(i -> normalized.getOrDefault(String.valueOf(i), 0.0)).toArray();
            var score = IntStream.range(0, levels).mapToDouble(i -> i * p[i]).sum();
            var mode = IntStream.range(0, levels).boxed().max(Comparator.comparingDouble(i -> p[i])).orElse(0);
            var center = (levels - 1) / 2.0;
            var uniformDeviation = IntStream.range(0, levels).mapToDouble(i -> Math.abs(i - center)).sum() / levels;
            var deviation = IntStream.range(0, levels).mapToDouble(i -> p[i] * Math.abs(i - mode)).sum();
            var confidence = uniformDeviation == 0 ? 1.0 : Math.max(0, 1 - deviation / uniformDeviation);
            var legend = new LinkedHashMap<String, String>();
            IntStream.range(0, levels).forEach(i -> legend.put(String.valueOf(i), criteria.get(i)));
            return new ScoreDecision(score, clamp(confidence), legend, normalized);
        }

    }

    /**
     * The probability that the statement is true. There is no confidence field: |2p - 1| is the
     * usual derived measure when one is needed.
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record NoulDecision(double noul) implements Decision {

        static NoulDecision of(Map<String, Double> probabilities) {
            var normalized = normalize(probabilities);
            return new NoulDecision(normalized.getOrDefault("true", 0.0));
        }

    }

    /**
     * Verbalized probabilities rarely sum to exactly 1, so they are rescaled; an all-zero
     * distribution becomes uniform.
     */
    private static Map<String, Double> normalize(Map<String, Double> probabilities) {
        var sum = probabilities.values().stream().mapToDouble(value -> Math.max(0, value)).sum();
        var result = new LinkedHashMap<String, Double>();
        probabilities.forEach((label, value) ->
                result.put(label, sum == 0 ? 1.0 / probabilities.size() : Math.max(0, value) / sum));
        return result;
    }

    private static double clamp(double value) {
        return Math.min(1, Math.max(0, value));
    }

}
