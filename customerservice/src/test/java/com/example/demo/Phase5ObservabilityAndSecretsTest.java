package com.example.demo;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import com.example.demo.dao.CustomerRepository;
import com.example.demo.model.Role;
import com.example.demo.service.AdminBootstrapRunner;

@SpringBootTest(properties = "eureka.client.enabled=false")
@AutoConfigureMockMvc
class Phase5ObservabilityAndSecretsTest {

	@Autowired
	private MockMvc mockMvc;

	@Test
	void exposesActuatorProbesAndCorrelationHeader() throws Exception {
		mockMvc.perform(get("/actuator/health").header("X-Request-Id", "req-cust-123"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("UP"))
				.andExpect(header().string("X-Request-Id", "req-cust-123"));

		mockMvc.perform(get("/actuator/health/readiness"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("UP"));

		mockMvc.perform(get("/actuator/health/liveness"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("UP"));
	}

	@Test
	void adminBootstrapFailsFastWhenEnabledWithoutPasswordSecret() {
		CustomerRepository repo = mock(CustomerRepository.class);
		PasswordEncoder encoder = mock(PasswordEncoder.class);
		when(repo.findByRoleIsNull()).thenReturn(java.util.List.of());
		when(repo.existsByRole(Role.ADMIN)).thenReturn(false);

		AdminBootstrapRunner runner = new AdminBootstrapRunner(
				repo, encoder, true, "Admin", "admin@example.com", "9999999999", "");

		assertThatThrownBy(runner::run)
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("ADMIN_BOOTSTRAP_PASSWORD");
	}
}
