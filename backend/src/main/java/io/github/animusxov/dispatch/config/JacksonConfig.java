package io.github.animusxov.dispatch.config;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.module.SimpleModule;
import java.io.IOException;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Serialises every {@link Instant} as ISO-8601 UTC with exactly three fraction digits
 * ({@code 2026-12-10T14:03:21.512Z}), as the API contract shows. The module is picked up by
 * Spring Boot's ObjectMapper, which is also used for STOMP messages.
 */
@Configuration(proxyBeanMethods = false)
public class JacksonConfig {

    private static final DateTimeFormatter INSTANT_MILLIS = new DateTimeFormatterBuilder()
            .appendInstant(3)
            .toFormatter();

    @Bean
    SimpleModule instantMillisModule() {
        SimpleModule module = new SimpleModule("instant-millis");
        module.addSerializer(Instant.class, new JsonSerializer<>() {
            @Override
            public void serialize(Instant value, JsonGenerator gen, SerializerProvider serializers) throws IOException {
                gen.writeString(INSTANT_MILLIS.format(value));
            }
        });
        return module;
    }
}
