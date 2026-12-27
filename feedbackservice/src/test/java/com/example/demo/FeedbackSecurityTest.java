package com.example.demo;

import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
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
import org.springframework.transaction.annotation.Transactional;

import com.example.demo.client.BookingClient;
import com.example.demo.client.CustomerClient;
import com.example.demo.client.TripClient;
import com.example.demo.dao.FeedbackRepository;
import com.example.demo.dto.BookingDto;
import com.example.demo.dto.CustomerDto;
import com.example.demo.dto.TripDto;
import com.example.demo.model.Feedback;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

@SpringBootTest(properties = "eureka.client.enabled=false")
@AutoConfigureMockMvc
@Transactional
class FeedbackSecurityTest {

	@MockitoBean
	private BookingClient bookingClient;

	@MockitoBean
	private CustomerClient customerClient;

	@MockitoBean
	private TripClient tripClient;

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private FeedbackRepository feedbackRepository;

	@Value("${app.jwt.secret}")
	private String secret;

	@BeforeEach
	void setUpStubs() {
		when(bookingClient.findById(anyInt())).thenAnswer(inv -> {
			int bookingId = inv.getArgument(0);
			BookingDto dto = new BookingDto();
			dto.setId(bookingId);
			dto.setCustomerid(bookingId == 999 ? 202 : 101);
			dto.setVehicleid(1);
			dto.setDurationDays(1);
			dto.setStatus("BOOKED");
			return dto;
		});
		when(customerClient.findById(anyInt())).thenAnswer(inv -> {
			int customerId = inv.getArgument(0);
			CustomerDto dto = new CustomerDto();
			dto.setId(customerId);
			dto.setName("Customer " + customerId);
			dto.setEmail("c" + customerId + "@example.com");
			dto.setMobile("9876543210");
			return dto;
		});
		when(tripClient.findById(anyInt())).thenAnswer(inv -> {
			int tripId = inv.getArgument(0);
			TripDto dto = new TripDto();
			dto.setId(tripId);
			dto.setTitle("Test Trip");
			dto.setDriverid(1);
			dto.setVehicleid(1);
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
	void enforcesOwnershipAndAdminOnlyDeleteOnFeedback() throws Exception {
		Feedback own = new Feedback();
		own.setBookingid(501);
		own.setCustomerid(101);
		own.setTripid(1);
		own.setRatingscore(5);
		own.setComments("Great ride");
		own.setFeedbackdate(LocalDate.now());
		own = feedbackRepository.save(own);

		Feedback other = new Feedback();
		other.setBookingid(502);
		other.setCustomerid(202);
		other.setTripid(1);
		other.setRatingscore(3);
		other.setComments("Other customer review");
		other.setFeedbackdate(LocalDate.now());
		other = feedbackRepository.save(other);

		String token101 = makeToken(101, "CUSTOMER");
		String adminToken = makeToken(1, "ADMIN");

		mockMvc.perform(get("/feedbacks")).andExpect(status().isUnauthorized());

		mockMvc.perform(get("/feedbacks")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token101))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[*].customerid", everyItem(is(101))));

		mockMvc.perform(get("/feedbacks/" + other.getId())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token101))
				.andExpect(status().isForbidden());

		mockMvc.perform(put("/feedbacks/" + other.getId())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token101)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"ratingscore\": 1, \"comments\": \"Hijack\"}"))
				.andExpect(status().isForbidden());

		mockMvc.perform(post("/feedbacks?bookingid=999&customerid=202&tripid=1")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token101)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"ratingscore\": 5, \"comments\": \"Spoofed\"}"))
				.andExpect(status().isForbidden());

		mockMvc.perform(post("/feedbacks?bookingid=503&customerid=202&tripid=1")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token101)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"ratingscore\": 5, \"comments\": \"My review\"}"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.customerid").value(101));

		// 404 for unknown feedback and 400 validation for invalid rating/blank comment
		mockMvc.perform(get("/feedbacks/999999")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token101))
				.andExpect(status().isNotFound());

		mockMvc.perform(post("/feedbacks?bookingid=503&tripid=1")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token101)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"ratingscore\": 9, \"comments\": \"\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fieldErrors.ratingscore").exists());

		mockMvc.perform(delete("/feedbacks/" + own.getId())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token101))
				.andExpect(status().isForbidden());

		mockMvc.perform(delete("/feedbacks/" + own.getId())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
				.andExpect(status().isOk());
	}
}
