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

import com.example.demo.client.BookClient;
import com.example.demo.client.TripClient;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties = "eureka.client.enabled=false")
@AutoConfigureMockMvc
@Transactional
class VehicleSecurityTest {

	@MockitoBean
	private BookClient bookClient;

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
		when(bookClient.existsByVehicleid(anyInt())).thenReturn(false);
		when(tripClient.existsByVehicleid(anyInt())).thenReturn(false);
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

		mockMvc.perform(get("/vehicles")).andExpect(status().isUnauthorized());

		mockMvc.perform(get("/vehicles")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
				.andExpect(status().isOk());

		mockMvc.perform(get("/vehicles/999999")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
				.andExpect(status().isNotFound());

		String payload = """
				{"vehicleName": "Test Sedan", "model": "2026", "type": "comfort", "dailyFee": 1200.50}
				""";

		mockMvc.perform(post("/vehicles")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content(payload))
				.andExpect(status().isForbidden());

		// Invalid vehicle request returns 400
		mockMvc.perform(post("/vehicles")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"vehicleName": "", "model": "2026", "type": "comfort", "dailyFee": 0}
						"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fieldErrors.dailyFee").exists());

		MvcResult created = mockMvc.perform(post("/vehicles")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content(payload))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.vehicleName").value("Test Sedan"))
				.andExpect(jsonPath("$.dailyFee").value(1200.50))
				.andReturn();

		int id = objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asInt();

		mockMvc.perform(put("/vehicles/" + id)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content(payload))
				.andExpect(status().isForbidden());

		mockMvc.perform(delete("/vehicles/" + id)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
				.andExpect(status().isForbidden());

		// Dependent bookings or trips block vehicle deletion with 409 Conflict
		when(bookClient.existsByVehicleid(id)).thenReturn(true);
		mockMvc.perform(delete("/vehicles/" + id)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
				.andExpect(status().isConflict());

		when(bookClient.existsByVehicleid(id)).thenReturn(false);
		mockMvc.perform(delete("/vehicles/" + id)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
				.andExpect(status().isOk());
	}
}
