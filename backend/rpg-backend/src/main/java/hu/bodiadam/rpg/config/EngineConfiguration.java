package hu.bodiadam.rpg.config;

import java.util.Random;
import java.util.random.RandomGenerator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class EngineConfiguration {

    @Bean
    public RandomGenerator randomGenerator() {
        return new Random();
    }
}