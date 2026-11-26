package pl.training.decisions;

import io.micrometer.observation.ObservationRegistry;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration
public class DecisionsConfig {

    @Bean
    public JevDecisionModel jevDecisionModel(@Value("${typesafe.base-url}") String baseUrl,
                                             @Value("${typesafe.api-key:}") String apiKey,
                                             @Value("${typesafe.model}") String model,
                                             ObservationRegistry observationRegistry) {
        var restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .defaultHeader("Authorization", "Bearer " + apiKey)
                .observationRegistry(observationRegistry)
                .build();
        return new JevDecisionModel(restClient, model);
    }

    @Bean
    public ChatDecisionModel chatDecisionModel(OpenAiChatModel chatModel, ObservationRegistry observationRegistry) {
        // no memory advisor: every decision is a stateless function of the state it is given
        return new ChatDecisionModel(ChatClient.builder(chatModel, observationRegistry, null, null).build());
    }

}
