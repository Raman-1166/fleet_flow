package com.example.demo.config;

import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.circuitbreaker.resilience4j.Resilience4JCircuitBreakerFactory;
import org.springframework.cloud.circuitbreaker.resilience4j.Resilience4JConfigBuilder;
import org.springframework.cloud.client.circuitbreaker.Customizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import feign.FeignException;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.timelimiter.TimeLimiterConfig;

@Configuration
public class FeignResilienceConfig {

	@Bean
	public Customizer<Resilience4JCircuitBreakerFactory> defaultFeignCircuitBreakerCustomizer(
			@Value("${app.feign.circuitbreaker.sliding-window-size:10}") int slidingWindowSize,
			@Value("${app.feign.circuitbreaker.minimum-number-of-calls:5}") int minimumNumberOfCalls,
			@Value("${app.feign.circuitbreaker.failure-rate-threshold:50}") float failureRateThreshold,
			@Value("${app.feign.circuitbreaker.wait-duration-seconds:15}") long waitDurationSeconds,
			@Value("${app.feign.circuitbreaker.permitted-calls-half-open:3}") int permittedCallsHalfOpen,
			@Value("${app.feign.timelimiter.timeout-seconds:4}") long timeoutSeconds) {
		CircuitBreakerConfig cbConfig = CircuitBreakerConfig.custom()
				.slidingWindowType(CircuitBreakerConfig.SlidingWindowType.COUNT_BASED)
				.slidingWindowSize(slidingWindowSize)
				.minimumNumberOfCalls(minimumNumberOfCalls)
				.failureRateThreshold(failureRateThreshold)
				.waitDurationInOpenState(Duration.ofSeconds(waitDurationSeconds))
				.permittedNumberOfCallsInHalfOpenState(permittedCallsHalfOpen)
				.automaticTransitionFromOpenToHalfOpenEnabled(true)
				.ignoreExceptions(
						FeignException.NotFound.class,
						FeignException.Forbidden.class,
						FeignException.Unauthorized.class,
						FeignException.BadRequest.class,
						FeignException.Conflict.class)
				.build();

		TimeLimiterConfig tlConfig = TimeLimiterConfig.custom()
				.timeoutDuration(Duration.ofSeconds(timeoutSeconds))
				.build();

		return factory -> factory.configureDefault(id -> new Resilience4JConfigBuilder(id)
				.circuitBreakerConfig(cbConfig)
				.timeLimiterConfig(tlConfig)
				.build());
	}
}