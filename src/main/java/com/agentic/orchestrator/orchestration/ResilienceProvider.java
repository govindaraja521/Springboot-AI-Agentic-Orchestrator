package com.agentic.orchestrator.orchestration;

import com.agentic.orchestrator.common.exception.DomainException;
import com.agentic.orchestrator.common.exception.ServiceUnavailableException;
import com.agentic.orchestrator.config.BankFlowProperties;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;
import io.github.resilience4j.retry.RetryRegistry;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * One circuit breaker and one retry policy per domain workflow, so an outage in one
 * domain does not stop the others.
 */
@Component
public class ResilienceProvider {

    private final CircuitBreakerRegistry breakers;
    private final RetryRegistry retries;

    public ResilienceProvider(BankFlowProperties props) {
        this.breakers = CircuitBreakerRegistry.of(CircuitBreakerConfig.custom()
                .slidingWindowSize(10)
                .minimumNumberOfCalls(5)
                .failureRateThreshold(60)
                .waitDurationInOpenState(Duration.ofSeconds(15))
                .ignoreExceptions(DomainException.class)
                .build());
        this.retries = RetryRegistry.of(RetryConfig.custom()
                .maxAttempts(Math.max(1, props.getReadRetryAttempts()))
                .waitDuration(Duration.ofMillis(150))
                .retryOnException(e -> e instanceof ServiceUnavailableException)
                .ignoreExceptions(CallNotPermittedException.class, DomainException.class)
                .build());
    }

    public CircuitBreaker breaker(String domain) {
        return breakers.circuitBreaker(domain);
    }

    public Retry retry(String domain) {
        return retries.retry(domain);
    }
}