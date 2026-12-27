package com.example.demo;

import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = "eureka.client.enabled=false")
@AutoConfigureMockMvc
class GatewayObservabilityTest {

	@Autowired
	private MockMvc mockMvc;

	@Test
	void healthAndProbesAreAccessibleWithoutAuth() throws Exception {
		mockMvc.perform(get("/actuator/health"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("UP"));

		mockMvc.perform(get("/actuator/health/liveness"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("UP"));

		mockMvc.perform(get("/actuator/health/readiness"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("UP"));
	}

	@Test
	void generatesAndSanitizesRequestCorrelationHeader() throws Exception {
		mockMvc.perform(get("/actuator/info"))
				.andExpect(status().isOk())
				.andExpect(header().exists("X-Request-Id"))
				.andExpect(header().string("X-Request-Id", matchesPattern("^[A-Za-z0-9._-]{1,64}$")));

		mockMvc.perform(get("/actuator/info").header("X-Request-Id", "trace-phase5-001"))
				.andExpect(status().isOk())
				.andExpect(header().string("X-Request-Id", "trace-phase5-001"));

		mockMvc.perform(get("/actuator/info").header("X-Request-Id", "bad\r\ninjection"))
				.andExpect(status().isOk())
				.andExpect(header().string("X-Request-Id", not("bad\r\ninjection")));
	}
}
