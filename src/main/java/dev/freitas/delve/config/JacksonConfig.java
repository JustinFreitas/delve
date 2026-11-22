package dev.freitas.delve.config;

import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.DeserializationFeature;

/**
 * Customizes Spring Boot 4's auto-configured Jackson 3 {@code JsonMapper} (which extends
 * {@code tools.jackson.databind.ObjectMapper}) so both MVC endpoints and {@code ObjectMapper}-injected
 * beans share one configuration. Unknown properties and explicit {@code null} primitives are tolerated
 * so older saves and LLM-authored JSON keep loading cleanly as schemas evolve.
 */
@Configuration
public class JacksonConfig {

    @Bean
    public JsonMapperBuilderCustomizer delveJacksonCustomizer() {
        return builder -> builder
                .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES);
    }
}
