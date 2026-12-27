package com.example.demo;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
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

import com.example.demo.client.DriverClient;
import com.example.demo.client.FeedbackClient;
import com.example.demo.client.VehicleClient;
import com.example.demo.dto.DriverDto;
import com.example.demo.dto.VehicleDto;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties = "eureka.client.enabled=false")
@AutoConfigureMockMvc
@Transactional
class TripSecurityTest {

	@MockitoBean
	private DriverClient driverClient;

	@MockitoBean
	private VehicleClient vehicleClient;

	@MockitoBean
	private FeedbackClient feedbackClient;

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ObjectMapper objectMapper;

	@Value("${app.jwt.secret}")
	private String secret;

	@BeforeEach
	void setUpStubs() {
		when(feedbackClient.existsByTripid(anyInt())).thenReturn(false);
		when(driverClient.findById(anyInt())).thenAnswer(inv -> {
			int id = inv.getArgument(0);
			DriverDto dto = new DriverDto();
			dto.setId(id);
			dto.setName("Driver " + id);
			dto.setEmail("drv" + id + "@example.com");
			dto.setLicenseNumber("DL-14-2026");
			dto.setSpecialization("Highway");
			return dto;
		});
		when(vehicleClient.findById(anyInt())).thenAnswer(inv -> {
			int id = inv.getArgument(0);
			VehicleDto dto = new VehicleDto();
			dto.setId(id);
			dto.setVehicleName("Neo Go");
			dto.setModel("Model G");
			dto.setType("go");
			dto.setDailyFee(new BigDecimal("1500.00"));
			return dto;
		});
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
	void enforcesReadForAuthenticatedWriteDeleteForAdminAndKeepsUserDuedate() throws Exception {
		String customerToken = makeToken(101, "CUSTOMER");
		String adminToken = makeToken(1, "ADMIN");

		mockMvc.perform(get("/trips")).andExpect(status().isUnauthorized());

		mockMvc.perform(get("/trips")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
				.andExpect(status().isOk());

		mockMvc.perform(get("/trips/999999")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
				.andExpect(status().isNotFound());

		String customDuedate = "2027-03-15";
		String payload = """
				{"title": "Airport Run", "routeDetails": "Hub -> T2", "duedate": "%s"}
				""".formatted(customDuedate);

		mockMvc.perform(post("/trips?driverid=1&vehicleid=1")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content(payload))
				.andExpect(status().isForbidden());

		// Validation error on missing duedate -> 400
		mockMvc.perform(post("/trips?driverid=1&vehicleid=1")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"title": "Missing Date", "routeDetails": "A -> B"}
						"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fieldErrors.duedate").exists());

		// User duedate is preserved verbatim on create
		MvcResult created = mockMvc.perform(post("/trips?driverid=1&vehicleid=1")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content(payload))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.title").value("Airport Run"))
				.andExpect(jsonPath("$.duedate").value(customDuedate))
				.andReturn();

		int id = objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asInt();

		// User duedate is also preserved on update
		String updatedDuedate = "2027-04-20";
		mockMvc.perform(put("/trips/" + id)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"title": "Airport Run Updated", "routeDetails": "Hub -> T3", "duedate": "%s"}
						""".formatted(updatedDuedate)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.duedate").value(updatedDuedate));

		mockMvc.perform(put("/trips/" + id)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content(payload))
				.andExpect(status().isForbidden());

		mockMvc.perform(delete("/trips/" + id)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
				.andExpect(status().isForbidden());

		// Dependent feedback blocks trip deletion with 409
		when(feedbackClient.existsByTripid(id)).thenReturn(true);
		mockMvc.perform(delete("/trips/" + id)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
				.andExpect(status().isConflict());

		when(feedbackClient.existsByTripid(id)).thenReturn(false);
		mockMvc.perform(delete("/trips/" + id)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
				.andExpect(status().isOk());
	}
}
