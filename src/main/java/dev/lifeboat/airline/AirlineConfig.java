package dev.lifeboat.airline;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class AirlineConfig {

    /** The fixed seed: every run of Lifeboat holds the same invented airline. */
    static final long SEED = 1L;

    @Bean
    Airline airline() {
        return AirlineGenerator.generate(SEED);
    }
}
