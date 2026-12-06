package com.ticketflow.bookingservice.config;

import feign.FeignException;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class Resilience4jConfig {

    @Bean
    public CircuitBreakerRegistry circuitBreakerRegistry(EventServiceResilienceProperties props) {
        CircuitBreakerConfig config = CircuitBreakerConfig.custom()
                .slidingWindowSize(props.getSlidingWindowSize())
                .minimumNumberOfCalls(props.getMinimumNumberOfCalls())
                .failureRateThreshold(props.getFailureRateThreshold())
                .waitDurationInOpenState(props.getWaitInOpenState())
                .permittedNumberOfCallsInHalfOpenState(props.getPermittedCallsInHalfOpenState())
                .slowCallDurationThreshold(props.getTimeLimit())
                // Ignore 404 and 400 errors - they are not failures
                .ignoreExceptions(
                        FeignException.NotFound.class,
                        FeignException.BadRequest.class
                )
                .build();

        return CircuitBreakerRegistry.of(config);
    }
}
