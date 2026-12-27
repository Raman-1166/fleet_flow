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

import java.math.BigDecimal;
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
import com.example.demo.dao.PaymentRepository;
import com.example.demo.dto.BookingDto;
import com.example.demo.dto.CustomerDto;
import com.example.demo.model.Payment;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

@SpringBootTest(properties = {
		"eureka.client.enabled=false",
		"spring.kafka.admin.auto-create=false",
		"spring.kafka.listener.auto-startup=false"
})
@AutoConfigureMockMvc
@Transactional
class PaymentSecurityTest {

	@MockitoBean
	private BookingClient bookingClient;

	@MockitoBean
	private CustomerClient customerClient;

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private PaymentRepository paymentRepository;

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
			dto.setDurationDays(2);
			dto.setTotalAmount(new BigDecimal("2500.50"));
			dto.setCurrency("INR");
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
	void enforcesOwnershipServerAmountAndAdminOnlyDeleteOnPayments() throws Exception {
		Payment own = new Payment();
		own.setBookingid(501);
		own.setCustomerid(101);
		own.setAmount(new BigDecimal("1000.00"));
		own.setCurrency("INR");
		own.setPaymentDate(LocalDate.now());
		own.setStatus("PAID");
		own = paymentRepository.save(own);

		Payment other = new Payment();
		other.setBookingid(502);
		other.setCustomerid(202);
		other.setAmount(new BigDecimal("1500.00"));
		other.setCurrency("INR");
		other.setPaymentDate(LocalDate.now());
		other.setStatus("PAID");
		other = paymentRepository.save(other);

		String token101 = makeToken(101, "CUSTOMER");
		String adminToken = makeToken(1, "ADMIN");

		mockMvc.perform(get("/payments")).andExpect(status().isUnauthorized());

		mockMvc.perform(get("/payments")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token101))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[*].customerid", everyItem(is(101))));

		mockMvc.perform(get("/payments/" + other.getId())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token101))
				.andExpect(status().isForbidden());

		mockMvc.perform(put("/payments/" + other.getId())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token101)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"amount\": 100, \"status\": \"REFUNDED\"}"))
				.andExpect(status().isForbidden());

		// Owner cannot mutate amount or status directly via PUT
		mockMvc.perform(put("/payments/" + own.getId())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token101)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"amount\": 1, \"status\": \"REFUNDED\"}"))
				.andExpect(status().isBadRequest());

		mockMvc.perform(post("/payments?bookingid=999&customerid=202")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token101)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"amount\": 500, \"status\": \"PAID\"}"))
				.andExpect(status().isForbidden());

		// Client amount and PAID status are ignored; server calculates INR amount and sets PENDING
		mockMvc.perform(post("/payments?bookingid=503&customerid=202")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token101)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"amount\": 1, \"status\": \"PAID\"}"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.customerid").value(101))
				.andExpect(jsonPath("$.status").value("PENDING"))
				.andExpect(jsonPath("$.currency").value("INR"))
				.andExpect(jsonPath("$.amount").value(2500.50));

		mockMvc.perform(delete("/payments/" + own.getId())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token101))
				.andExpect(status().isForbidden());

		// Deleting a PAID payment is blocked with 409 Conflict even for ADMIN
		mockMvc.perform(delete("/payments/" + own.getId())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
				.andExpect(status().isConflict());

		// Deleting a CANCELLED payment when booking is cancelled or absent succeeds for ADMIN
		Payment cancelled = new Payment();
		cancelled.setBookingid(504);
		cancelled.setCustomerid(101);
		cancelled.setAmount(new BigDecimal("1000.00"));
		cancelled.setCurrency("INR");
		cancelled.setPaymentDate(LocalDate.now());
		cancelled.setStatus("CANCELLED");
		cancelled = paymentRepository.save(cancelled);

		// Linked booking 504 is still BOOKED -> blocked with 409
		mockMvc.perform(delete("/payments/" + cancelled.getId())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
				.andExpect(status().isConflict());

		when(bookingClient.findById(504)).thenReturn(null);
		mockMvc.perform(delete("/payments/" + cancelled.getId())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
				.andExpect(status().isOk());
	}
}
