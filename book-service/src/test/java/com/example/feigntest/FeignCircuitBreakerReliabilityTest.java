package com.example.feigntest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import com.example.demo.BookServiceApplication;
import com.example.demo.exception.DownstreamServiceUnavailableException;
import com.sun.net.httpserver.HttpServer;

import feign.FeignException;

@SpringBootTest(
		classes = {
				BookServiceApplication.class,
				FeignCircuitBreakerReliabilityTest.TestFeignConfig.class
		},
		properties = {
				"eureka.client.enabled=false",
				"spring.kafka.admin.auto-create=false",
				"spring.task.scheduling.enabled=false",
				"spring.cloud.openfeign.circuitbreaker.enabled=true",
				"spring.cloud.openfeign.client.config.default.connect-timeout=1000",
				"spring.cloud.openfeign.client.config.default.read-timeout=400",
				"app.feign.circuitbreaker.sliding-window-size=4",
				"app.feign.circuitbreaker.minimum-number-of-calls=4",
				"app.feign.circuitbreaker.failure-rate-threshold=50",
				"app.feign.circuitbreaker.wait-duration-seconds=30",
				"app.feign.timelimiter.timeout-seconds=1"
		})
public class FeignCircuitBreakerReliabilityTest {

	private static HttpServer server;
	private static int port;
	private static final AtomicInteger statusCode = new AtomicInteger(200);
	private static final AtomicLong delayMs = new AtomicLong(0);
	private static final AtomicInteger serverHits = new AtomicInteger(0);

	@BeforeAll
	static void startMockDownstream() throws IOException {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		port = server.getAddress().getPort();
		server.createContext("/downstream/", exchange -> {
			serverHits.incrementAndGet();
			long sleep = delayMs.get();
			if (sleep > 0) {
				try {
					Thread.sleep(sleep);
				} catch (InterruptedException ignored) {
					Thread.currentThread().interrupt();
				}
			}
			int code = statusCode.get();
			byte[] body = ("status-" + code).getBytes(StandardCharsets.UTF_8);
			exchange.sendResponseHeaders(code, body.length);
			try (OutputStream os = exchange.getResponseBody()) {
				os.write(body);
			}
		});
		server.start();
	}

	@AfterAll
	static void stopMockDownstream() {
		if (server != null) {
			server.stop(0);
		}
	}

	@DynamicPropertySource
	static void registerUrl(DynamicPropertyRegistry registry) {
		registry.add("test.downstream.url", () -> "http://127.0.0.1:" + port);
	}

	@FeignClient(
			name = "test-downstream",
			url = "${test.downstream.url}",
			fallbackFactory = TestDownstreamFallbackFactory.class)
	public interface TestDownstreamClient {
		@GetMapping("/downstream/{id}")
		String fetch(@PathVariable("id") int id);
	}

	public static class TestDownstreamFallbackFactory implements FallbackFactory<TestDownstreamClient> {
		@Override
		public TestDownstreamClient create(Throwable cause) {
			return id -> {
				Throwable cur = cause;
				while (cur != null) {
					if (cur instanceof FeignException.FeignClientException clientEx) {
						throw clientEx;
					}
					cur = cur.getCause();
				}
				throw new DownstreamServiceUnavailableException("Downstream unavailable");
			};
		}
	}

	@Configuration
	@EnableFeignClients(clients = TestDownstreamClient.class)
	public static class TestFeignConfig {
		@Bean
		public TestDownstreamFallbackFactory testDownstreamFallbackFactory() {
			return new TestDownstreamFallbackFactory();
		}
	}

	@Autowired
	private TestDownstreamClient client;

	@Test
	void timesOutAndOpensCircuitBreakerOnFailuresWhilePreserving404() {
		// 1. Healthy call succeeds
		statusCode.set(200);
		delayMs.set(0);
		assertThat(client.fetch(1)).isEqualTo("status-200");

		// 2. 404 propagates as FeignException.NotFound and is ignored by CB
		statusCode.set(404);
		assertThatThrownBy(() -> client.fetch(2)).isInstanceOf(FeignException.NotFound.class);

		// 3. Slow response triggers Feign read timeout (400ms) -> fallback throws DownstreamServiceUnavailableException
		statusCode.set(200);
		delayMs.set(1200);
		assertThatThrownBy(() -> client.fetch(3))
				.isInstanceOf(DownstreamServiceUnavailableException.class);

		// 4. Repeated timeouts/500s open the circuit breaker after minimumNumberOfCalls=4
		statusCode.set(500);
		delayMs.set(0);
		for (int i = 0; i < 4; i++) {
			int idArg = 10 + i;
			assertThatThrownBy(() -> client.fetch(idArg))
					.isInstanceOf(DownstreamServiceUnavailableException.class);
		}

		// 5. Once circuit is OPEN, calls fail fast via fallback without hitting HTTP server
		int hitsBeforeShortCircuit = serverHits.get();
		assertThatThrownBy(() -> client.fetch(99))
				.isInstanceOf(DownstreamServiceUnavailableException.class);
		assertThat(serverHits.get()).isEqualTo(hitsBeforeShortCircuit);
	}
}
