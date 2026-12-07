package hu.bodiadam.rpg.config;

import java.net.http.HttpClient;
import java.time.Duration;

import hu.bodiadam.rpg.application.intent.GeminiIntentClassifier;
import hu.bodiadam.rpg.application.intent.IntentClassifier;
import hu.bodiadam.rpg.application.intent.JevIntentClassifier;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import tools.jackson.databind.ObjectMapper;

@Configuration(proxyBeanMethods = false)
public class IntentProviderConfiguration {

    @Bean
    HttpClient intentHttpClient() {
        return HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    }

    @Bean
    IntentClassifier intentClassifier(@Qualifier("intentHttpClient") HttpClient httpClient, ObjectMapper objectMapper, Environment environment) {
        String provider = environment.getRequiredProperty("game.intent.provider");
        return switch (provider) {
            case "gemini" -> new GeminiIntentClassifier(
                    httpClient,
                    objectMapper,
                    environment.getRequiredProperty("game.intent.gemini.api-key"),
                    environment.getRequiredProperty("game.intent.gemini.model"));
            case "jev" -> new JevIntentClassifier(
                    httpClient,
                    objectMapper,
                    environment.getRequiredProperty("game.intent.jev.api-key"),
                    environment.getRequiredProperty("game.intent.jev.model"));
            default -> throw new IllegalArgumentException("Unsupported game.intent.provider: " + provider + ". Expected gemini or jev.");
        };

    }
}