package com.wealthpulse.voicebackend.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

@Configuration
public class JacksonConfig {

    @Bean
    @Primary // Projede başka bir ObjectMapper varsa, varsayılan olarak bunu kullan.
    public ObjectMapper objectMapper() {
        ObjectMapper mapper = new ObjectMapper();

        return mapper;
    }
}