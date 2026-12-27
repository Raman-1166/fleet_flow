package com.example.demo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import com.example.demo.client.BookClient;
import com.example.demo.client.FeedbackClient;
import com.example.demo.client.PaymentClient;
import com.example.demo.dao.CustomerRepository;
import com.example.demo.model.Customer;
import com.example.demo.model.Role;
import com.example.demo.security.JwtService;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties = {
		"eureka.client.enabled=false",
		"app.admin.bootstrap.enabled=true",
		"app.admin.bootstrap.email=admin@fleetflow.local",
		"app.admin.bootstrap.mobile=9999999999",
		"app.admin.bootstrap.password=TestOnlyAdminPass#123"
})
@AutoConfigureMockMvc
@Transactional
class AuthAndCustomerSecurityTest {

	@MockitoBean
	private BookClient bookClient;

	@MockitoBean
	private PaymentClient paymentClient;

	@MockitoBean
	private FeedbackClient feedbackClient;

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private CustomerRepository customerRepository;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Autowired
	private JwtService jwtService;

	@Autowired
	private ObjectMapper objectMapper;

	@BeforeEach
	void setUpStubs() {
		when(bookClient.existsByCustomerid(anyInt())).thenReturn(false);
		when(paymentClient.existsByCustomerid(anyInt())).thenReturn(false);
		when(feedbackClient.existsByCustomerid(anyInt())).thenReturn(false);
	}

	@Test
	void registersCustomerHashesPasswordAndEnforcesSelfOnlyAccess() throws Exception {
		String registerBody = """
				{
				  "name": "Phase One User",
				  "email": "phase1user@example.com",
				  "mobile": "9876543210",
				  "password": "Password123!"
				}
				""";

		MvcResult regResult = mockMvc.perform(post("/auth/register")
				.contentType(MediaType.APPLICATION_JSON)
				.content(registerBody))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.token").isNotEmpty())
				.andExpect(jsonPath("$.user.email").value("phase1user@example.com"))
				.andExpect(jsonPath("$.user.role").value("CUSTOMER"))
				.andExpect(jsonPath("$.user.passwordHash").doesNotExist())
				.andReturn();

		JsonNode regJson = objectMapper.readTree(regResult.getResponse().getContentAsString());
		String token = regJson.get("token").asText();
		int userId = regJson.get("user").get("id").asInt();

		Customer saved = customerRepository.findById(userId).orElseThrow();
		assertThat(saved.getPasswordHash()).isNotEqualTo("Password123!");
		assertThat(passwordEncoder.matches("Password123!", saved.getPasswordHash())).isTrue();

		// Duplicate registration rejected
		mockMvc.perform(post("/auth/register")
				.contentType(MediaType.APPLICATION_JSON)
				.content(registerBody))
				.andExpect(status().isConflict());

		// Login with valid password succeeds
		mockMvc.perform(post("/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"email": "phase1user@example.com", "password": "Password123!"}
						"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.token").isNotEmpty());

		// Login with wrong password returns 401
		mockMvc.perform(post("/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"email": "phase1user@example.com", "password": "WrongPassword"}
						"""))
				.andExpect(status().isUnauthorized());

		// Unauthenticated access returns 401
		mockMvc.perform(get("/customers/me"))
				.andExpect(status().isUnauthorized());

		// Authenticated customer reads and updates /customers/me
		mockMvc.perform(get("/customers/me")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(userId));

		mockMvc.perform(put("/customers/me")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"name": "Updated Name", "email": "phase1user@example.com", "mobile": "9123456789"}
						"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.name").value("Updated Name"));

		// Customer cannot list all customers or delete or view another customer
		mockMvc.perform(get("/customers")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isForbidden());

		mockMvc.perform(get("/customers/" + (userId + 999))
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isForbidden());

		mockMvc.perform(delete("/customers/" + userId)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isForbidden());
	}

	@Test
	void legacyCustomerCanClaimPasswordOnceAndNotOverwriteAfterward() throws Exception {
		Customer legacy = new Customer();
		legacy.setName("Legacy User");
		legacy.setEmail("legacy@example.com");
		legacy.setMobile("9000011111");
		legacy.setPasswordHash(null);
		legacy.setRole(Role.CUSTOMER);
		legacy = customerRepository.save(legacy);

		// Login before password setup returns 409 PASSWORD_SETUP_REQUIRED
		mockMvc.perform(post("/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"email": "legacy@example.com", "password": "any"}
						"""))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("PASSWORD_SETUP_REQUIRED"));

		// Wrong mobile rejected
		mockMvc.perform(post("/auth/set-password")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"email": "legacy@example.com", "mobile": "9999999999", "newPassword": "NewPassword123"}
						"""))
				.andExpect(status().isUnauthorized());

		// Valid email + mobile claims password
		mockMvc.perform(post("/auth/set-password")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"email": "legacy@example.com", "mobile": "9000011111", "newPassword": "NewPassword123"}
						"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.token").isNotEmpty())
				.andExpect(jsonPath("$.user.id").value(legacy.getId()));

		// Second claim attempt blocked
		mockMvc.perform(post("/auth/set-password")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"email": "legacy@example.com", "mobile": "9000011111", "newPassword": "AnotherPassword123"}
						"""))
				.andExpect(status().isConflict());
	}

	@Test
	void adminCanListAndDeleteCustomers() throws Exception {
		Customer target = new Customer();
		target.setName("Deletable User");
		target.setEmail("deletable@example.com");
		target.setMobile("9111122222");
		target.setPasswordHash(passwordEncoder.encode("Password123!"));
		target.setRole(Role.CUSTOMER);
		target = customerRepository.save(target);

		Customer admin = customerRepository.findFirstByEmailIgnoreCase("admin@fleetflow.local").orElseThrow();
		String adminToken = jwtService.generateToken(admin);

		mockMvc.perform(get("/customers")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].passwordHash").doesNotExist());

		// Missing customer -> 404, malformed JSON -> 400 safe error message
		mockMvc.perform(get("/customers/999999")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
				.andExpect(status().isNotFound());

		mockMvc.perform(post("/customers")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{bad-json"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("Malformed or invalid request input."));

		// Self deletion blocked with 409
		mockMvc.perform(delete("/customers/" + admin.getId())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
				.andExpect(status().isConflict());

		// Dependent bookings block customer deletion with 409
		when(bookClient.existsByCustomerid(target.getId())).thenReturn(true);
		mockMvc.perform(delete("/customers/" + target.getId())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
				.andExpect(status().isConflict());

		when(bookClient.existsByCustomerid(target.getId())).thenReturn(false);
		mockMvc.perform(delete("/customers/" + target.getId())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
				.andExpect(status().isOk());
	}
}
