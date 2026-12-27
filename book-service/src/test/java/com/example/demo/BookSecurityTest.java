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

import com.example.demo.clients.CustomerClients;
import com.example.demo.clients.FeedbackClient;
import com.example.demo.clients.PaymentClient;
import com.example.demo.clients.VehicleClient;
import com.example.demo.dao.BookRepository;
import com.example.demo.dao.OutboxEventRepository;
import com.example.demo.dto.CustomerDto;
import com.example.demo.dto.VehicleDto;
import com.example.demo.model.Booking;
import com.example.demo.model.OutboxEvent;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties = {
		"eureka.client.enabled=false",
		"spring.kafka.admin.auto-create=false",
		"spring.kafka.producer.properties.max.block.ms=100"
})
@AutoConfigureMockMvc
@Transactional
class BookSecurityTest {

	@MockitoBean
	private CustomerClients customerClients;

	@MockitoBean
	private VehicleClient vehicleClient;

	@MockitoBean
	private PaymentClient paymentClient;

	@MockitoBean
	private FeedbackClient feedbackClient;

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private BookRepository bookRepository;

	@Autowired
	private OutboxEventRepository outboxEventRepository;

	@Autowired
	private ObjectMapper objectMapper;

	@Value("${app.jwt.secret}")
	private String secret;

	@BeforeEach
	void setUpStubs() {
		when(paymentClient.existsByBookingid(anyInt())).thenReturn(false);
		when(feedbackClient.existsByBookingid(anyInt())).thenReturn(false);
		when(customerClients.findById(anyInt())).thenAnswer(inv -> {
			int id = inv.getArgument(0);
			CustomerDto dto = new CustomerDto();
			dto.setId(id);
			dto.setName("Customer " + id);
			dto.setEmail("c" + id + "@example.com");
			dto.setMobile("9876543210");
			return dto;
		});
		when(vehicleClient.findById(anyInt())).thenAnswer(inv -> {
			int id = inv.getArgument(0);
			VehicleDto v = new VehicleDto();
			v.setId(id);
			v.setVehicleName("Neo Go");
			v.setModel("Model G");
			v.setType("go");
			v.setDailyFee(new BigDecimal("500.50"));
			return v;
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
	void customerCanOnlySeeOwnBookingsAndCustomerIdComesFromToken() throws Exception {
		int testVehicleId = 9877;
		LocalDate startDate = LocalDate.now().plusDays(10);

		Booking own = new Booking();
		own.setCustomerid(101);
		own.setVehicleid(testVehicleId);
		own.setDurationDays(2);
		own.setBookingDate(LocalDate.now());
		own.setStartDate(startDate);
		own.setEndDate(startDate.plusDays(1));
		own.setTotalAmount(new BigDecimal("1001.00"));
		own.setCurrency("INR");
		own.setStatus("BOOKED");
		own = bookRepository.save(own);

		Booking other = new Booking();
		other.setCustomerid(202);
		other.setVehicleid(testVehicleId);
		other.setDurationDays(3);
		other.setBookingDate(LocalDate.now());
		other.setStartDate(startDate.plusDays(5));
		other.setEndDate(startDate.plusDays(7));
		other.setTotalAmount(new BigDecimal("1501.50"));
		other.setCurrency("INR");
		other.setStatus("BOOKED");
		other = bookRepository.save(other);

		String token101 = makeToken(101, "CUSTOMER");
		String adminToken = makeToken(1, "ADMIN");

		mockMvc.perform(get("/books")).andExpect(status().isUnauthorized());

		mockMvc.perform(get("/books")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token101))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[*].customerid", everyItem(is(101))));

		mockMvc.perform(get("/books/" + other.getId())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token101))
				.andExpect(status().isForbidden());

		mockMvc.perform(put("/books/" + other.getId())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token101)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"startDate\": \"" + startDate.plusDays(20) + "\", \"durationDays\": 5}"))
				.andExpect(status().isForbidden());

		LocalDate nonOverlappingStart = startDate.plusDays(12);
		var createdRes = mockMvc.perform(post("/books?customerid=202&vehicleid=" + testVehicleId)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token101)
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{
						  "startDate": "%s",
						  "durationDays": 2,
						  "totalAmount": 1,
						  "status": "PAID"
						}
						""".formatted(nonOverlappingStart)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.customerid").value(101))
				.andExpect(jsonPath("$.status").value("BOOKED"))
				.andExpect(jsonPath("$.currency").value("INR"))
				.andExpect(jsonPath("$.totalAmount").value(1001.00))
				.andReturn();

		int createdBookingId = objectMapper.readTree(createdRes.getResponse().getContentAsString()).get("id").asInt();
		var outboxEvents = outboxEventRepository.findByAggregateIdOrderByIdAsc(String.valueOf(createdBookingId));
		org.assertj.core.api.Assertions.assertThat(outboxEvents).hasSize(1);
		org.assertj.core.api.Assertions.assertThat(outboxEvents.get(0).getEventType()).isEqualTo("BOOKING_CREATED");
		org.assertj.core.api.Assertions.assertThat(outboxEvents.get(0).getStatus()).isEqualTo(OutboxEvent.STATUS_PENDING);

		mockMvc.perform(delete("/books/" + own.getId())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token101))
				.andExpect(status().isForbidden());

		// Dependent payments or feedback block booking deletion with 409 Conflict
		when(paymentClient.existsByBookingid(own.getId())).thenReturn(true);
		mockMvc.perform(delete("/books/" + own.getId())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
				.andExpect(status().isConflict());

		when(paymentClient.existsByBookingid(own.getId())).thenReturn(false);
		mockMvc.perform(delete("/books/" + own.getId())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
				.andExpect(status().isOk());
	}
}
