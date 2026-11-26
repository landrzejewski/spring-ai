package pl.training.decisions;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

/**
 * One question asked of a decision model. The three primitives mirror the System One API (Jev):
 * a question does not ask for text, it declares the shape of the answer - a label from a closed
 * set, a level on an ordered scale, or a probability that a statement is true.
 * <p>
 * The labels are the contract: the model can only distribute probability over them, so a
 * decision can never be an unparseable string or a label that does not exist.
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
@JsonSubTypes({
        @JsonSubTypes.Type(value = DecisionQuestion.Choice.class, name = "choice"),
        @JsonSubTypes.Type(value = DecisionQuestion.Score.class, name = "score"),
        @JsonSubTypes.Type(value = DecisionQuestion.Noul.class, name = "noul")
})
@JsonInclude(JsonInclude.Include.NON_NULL)
public sealed interface DecisionQuestion {

    String instructions();

    /**
     * The labels the model distributes probability over.
     */
    List<String> labels();

    /**
     * Picks one label from a closed set. Each label maps to a description of when it applies.
     */
    record Choice(String instructions, Map<String, String> criteria) implements DecisionQuestion {

        @Override
        public List<String> labels() {
            return List.copyOf(criteria.keySet());
        }

    }

    /**
     * Places the state on an ordered scale. The position in the list is the level, starting at 0,
     * so the answer is a number that can be compared and averaged - not just a category.
     */
    record Score(String instructions, List<String> criteria) implements DecisionQuestion {

        @Override
        public List<String> labels() {
            return IntStream.range(0, criteria.size()).mapToObj(String::valueOf).toList();
        }

    }

    /**
     * A yes/no question answered with the probability of "yes". The criteria optionally describe
     * what counts as true and as false.
     */
    record Noul(String instructions, NoulCriteria criteria) implements DecisionQuestion {

        @Override
        public List<String> labels() {
            return List.of("true", "false");
        }

    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record NoulCriteria(@JsonProperty("true") String whenTrue, @JsonProperty("false") String whenFalse) {
    }

    static Choice choice(String instructions, Map<String, String> criteria) {
        return new Choice(instructions, criteria);
    }

    static Score score(String instructions, List<String> criteria) {
        return new Score(instructions, criteria);
    }

    static Noul noul(String instructions) {
        return new Noul(instructions, null);
    }

}
