package net.booksnap.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
public class ClockConfig {

    // Same zone as the LocalDate.now() that dates the loans, or period bounds shift by a day around midnight
    @Bean
    public Clock clock() {
        return Clock.systemDefaultZone();
    }
}
