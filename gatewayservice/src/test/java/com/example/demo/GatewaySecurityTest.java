package com.example.demo;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.Date;

import javax.crypto.SecretKey;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.client.HttpServerErrorException;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.RequestDispatcher;

@SpringBootTest(properties = "eureka.client.enabled=false")
@AutoConfigureMockMvc
class GatewaySecurityTest {

	@Autowired
	private MockMvc mockMvc;

	@Value("${app.jwt.secret}")
	private String secret;

	private String makeToken(int customerId, String email, String role) {
		SecretKey key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
		long now = System.currentTimeMillis();
		return Jwts.builder()
				.subject(email)
				.claim("customerId", customerId)
				.claim("role", role)
				.issuedAt(new Date(now))
				.expiration(new Date(now + 3600_000))
				.signWith(key)
				.compact();
	}

	@Test
	void rejectsUnauthenticatedAndInvalidTokensWith401() throws Exception {
		mockMvc.perform(get("/books")).andExpect(status().isUnauthorized());
		mockMvc.perform(get("/customers/me")).andExpect(status().isUnauthorized());
		mockMvc.perform(post("/payments/orders")).andExpect(status().isUnauthorized());
		mockMvc.perform(get("/vehicles")
				.header(HttpHeaders.AUTHORIZATION, "Bearer invalid.jwt.token"))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void rejectsCustomerOnAdminRoutesWith403() throws Exception {
		String customerToken = makeToken(10, "cust@example.com", "CUSTOMER");

		mockMvc.perform(get("/customers")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
				.andExpect(status().isForbidden());

		mockMvc.perform(post("/vehicles")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
				.andExpect(status().isForbidden());

		mockMvc.perform(put("/drivers/1")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
				.andExpect(status().isForbidden());

		mockMvc.perform(delete("/books/1")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
				.andExpect(status().isForbidden());

		mockMvc.perform(delete("/trips/1")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
				.andExpect(status().isForbidden());

		mockMvc.perform(get("/books/exists?vehicleid=1")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
				.andExpect(status().isForbidden());
	}

	@Test
	void permitsInternalErrorDispatchWithoutMaskingAs401() throws Exception {
		// External direct GET /error must still require authentication
		mockMvc.perform(get("/error"))
				.andExpect(status().isUnauthorized());

		// Internal container ERROR dispatch (e.g. LoadBalancer 503) must preserve status instead of 401
		mockMvc.perform(get("/error").with(req -> {
			req.setDispatcherType(DispatcherType.ERROR);
			req.setAttribute(RequestDispatcher.ERROR_STATUS_CODE, 503);
			return req;
		})).andExpect(status().isServiceUnavailable());
	}

	@Test
	void allowsRazorpayWebhookThroughGatewayWithoutJwt() throws Exception {
		// Permit-all passes SecurityFilterChain without JWT and reaches the LoadBalancer route
		// (which fails with 503 in isolated MockMvc because eureka.client.enabled=false)
		try {
			int status = mockMvc.perform(post("/payments/webhook")
					.contentType(MediaType.APPLICATION_JSON)
					.content("{\"event\":\"payment.captured\"}"))
					.andReturn().getResponse().getStatus();
			if (status == 401 || status == 403) {
				throw new AssertionError("Webhook route unexpectedly blocked by security with " + status);
			}
		} catch (Exception ex) {
			Throwable cur = ex;
			while (cur != null && !(cur instanceof HttpServerErrorException)) {
				cur = cur.getCause();
			}
			if (cur == null) {
				throw ex;
			}
		}
	}
}
