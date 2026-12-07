package com.disasterintelligence.core.alerts;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
public class AlertClockConfiguration {

    @Bean
    Clock alertClock() {
        return Clock.systemUTC();
    }
}
