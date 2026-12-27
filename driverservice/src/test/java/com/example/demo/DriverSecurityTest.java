package com.example.demo;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.Date;

import javax.crypto.SecretKey;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import com.example.demo.client.TripClient;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties = "eureka.client.enabled=false")
@AutoConfigureMockMvc
@Transactional
class DriverSecurityTest {

	@MockitoBean
	private TripClient tripClient;

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ObjectMapper objectMapper;

	@Value("${app.jwt.secret}")
	private String secret;

	@BeforeEach
	void setUpStubs() {
		when(tripClient.existsByDriverid(anyInt())).thenReturn(false);
	}

	private String makeToken(int customerId, String role) {
		SecretKey key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
		long now = System.currentTimeMillis();
		return Jwts.builder()
				.subject("user" + customerId + "@example.com")
				.claim("customerId", customerId)
				.claim("role", role)
				.issuedAt(new Date(now))
				.expiration(new Date(now + 3600_000))
				.signWith(key)
				.compact();
	}

	@Test
	void enforcesReadForAuthenticatedAndWriteDeleteForAdminOnly() throws Exception {
		String customerToken = makeToken(101, "CUSTOMER");
		String adminToken = makeToken(1, "ADMIN");

		mockMvc.perform(get("/drivers")).andExpect(status().isUnauthorized());

		mockMvc.perform(get("/drivers")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
				.andExpect(status().isOk());

		mockMvc.perform(get("/drivers/999999")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
				.andExpect(status().isNotFound());

		String payload = """
				{"name": "Test Driver", "email": "drv-phase3@example.com", "licenseNumber": "DL-14-2026-AB", "specialization": "EV"}
				""";

		mockMvc.perform(post("/drivers")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content(payload))
				.andExpect(status().isForbidden());

		// Invalid input returns 400 with validation details
		mockMvc.perform(post("/drivers")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"name": "", "email": "not-an-email", "licenseNumber": "", "specialization": "EV"}
						"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fieldErrors.email").exists());

		MvcResult created = mockMvc.perform(post("/drivers")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content(payload))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.name").value("Test Driver"))
				.andExpect(jsonPath("$.licenseNumber").value("DL-14-2026-AB"))
				.andReturn();

		int id = objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asInt();

		// Duplicate license/email returns 409 Conflict
		mockMvc.perform(post("/drivers")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content(payload))
				.andExpect(status().isConflict());

		mockMvc.perform(put("/drivers/" + id)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content(payload))
				.andExpect(status().isForbidden());

		mockMvc.perform(delete("/drivers/" + id)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
				.andExpect(status().isForbidden());

		// Dependency check blocks driver deletion with 409
		when(tripClient.existsByDriverid(id)).thenReturn(true);
		mockMvc.perform(delete("/drivers/" + id)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
				.andExpect(status().isConflict());

		when(tripClient.existsByDriverid(id)).thenReturn(false);
		mockMvc.perform(delete("/drivers/" + id)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
				.andExpect(status().isOk());
	}
}
