package com.wealthpulse.voicebackend.config;

import org.springframework.amqp.core.Queue;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;


@Configuration
public class RabbitConfig {

    @Bean
    public Queue voiceCommandQueue(){
        return new Queue("ai_voice_commands", true);
    }

    @Bean
    public Queue voiceResponseQueue() {
        return new Queue("ai_voice_responses", true);
    }
}
