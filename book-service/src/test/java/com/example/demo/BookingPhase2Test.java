package com.example.demo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import javax.crypto.SecretKey;

import org.junit.jupiter.api.AfterEach;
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

import com.example.demo.clients.CustomerClients;
import com.example.demo.clients.FeedbackClient;
import com.example.demo.clients.PaymentClient;
import com.example.demo.clients.VehicleClient;
import com.example.demo.dao.BookRepository;
import com.example.demo.dao.OutboxEventRepository;
import com.example.demo.dto.CustomerDto;
import com.example.demo.dto.VehicleDto;
import com.example.demo.model.Booking;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties = {
		"eureka.client.enabled=false",
		"spring.kafka.admin.auto-create=false",
		"spring.kafka.producer.properties.max.block.ms=100"
})
@AutoConfigureMockMvc
class BookingPhase2Test {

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

	private final List<Integer> createdIds = Collections.synchronizedList(new ArrayList<>());
	private static final int TEST_VEHICLE_ID = 9876;

	@BeforeEach
	void setUpStubs() {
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
			v.setVehicleName("Mahindra XUV700");
			v.setModel("AX7");
			v.setType("SUV");
			v.setDailyFee(new BigDecimal("2500.75"));
			return v;
		});
	}

	@AfterEach
	void cleanUpCreatedBookings() {
		for (Integer id : createdIds) {
			outboxEventRepository.deleteAll(outboxEventRepository.findByAggregateIdOrderByIdAsc(String.valueOf(id)));
			bookRepository.deleteById(id);
		}
		createdIds.clear();
		for (Booking leftover : bookRepository.findActiveByVehicleId(TEST_VEHICLE_ID)) {
			outboxEventRepository.deleteAll(
					outboxEventRepository.findByAggregateIdOrderByIdAsc(String.valueOf(leftover.getId())));
			bookRepository.deleteById(leftover.getId());
		}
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
	void quickAndEstimateEndpointsAreRemoved() throws Exception {
		String token = makeToken(101, "CUSTOMER");

		mockMvc.perform(post("/books/estimate")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"pickup\":\"A\",\"dropoff\":\"B\",\"rideType\":\"go\"}"))
				.andExpect(status().isNotFound());

		mockMvc.perform(post("/books/quick")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"pickup\":\"A\",\"dropoff\":\"B\",\"rideType\":\"go\"}"))
				.andExpect(status().isNotFound());
	}

	@Test
	void calculatesAmountOnServerInInrAndPreventsOverlaps() throws Exception {
		String token101 = makeToken(101, "CUSTOMER");
		String token202 = makeToken(202, "CUSTOMER");

		LocalDate baseStart = LocalDate.now().plusDays(30);

		// Reject past startDate and non-positive durationDays
		mockMvc.perform(post("/books?vehicleid=" + TEST_VEHICLE_ID)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token101)
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"startDate": "%s", "durationDays": 2}
						""".formatted(LocalDate.now().minusDays(1))))
				.andExpect(status().isBadRequest());

		// Client attempts to spoof totalAmount=1 and status=PAID -> server ignores both
		MvcResult res = mockMvc.perform(post("/books?vehicleid=" + TEST_VEHICLE_ID)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token101)
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"startDate": "%s", "durationDays": 3, "totalAmount": 1.00, "status": "PAID"}
						""".formatted(baseStart)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.status").value("BOOKED"))
				.andExpect(jsonPath("$.currency").value("INR"))
				.andExpect(jsonPath("$.totalAmount").value(7502.25))
				.andExpect(jsonPath("$.startDate").value(baseStart.toString()))
				.andExpect(jsonPath("$.endDate").value(baseStart.plusDays(2).toString()))
				.andReturn();

		int bookingId = objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asInt();
		createdIds.add(bookingId);

		// Overlapping request from another customer fails with 409 Conflict
		mockMvc.perform(post("/books?vehicleid=" + TEST_VEHICLE_ID)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token202)
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"startDate": "%s", "durationDays": 2}
						""".formatted(baseStart.plusDays(1))))
				.andExpect(status().isConflict());

		// Update booking durationDays ignores client status/totalAmount and recalculates in INR
		mockMvc.perform(put("/books/" + bookingId)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token101)
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"startDate": "%s", "durationDays": 2, "totalAmount": 5, "status": "CONFIRMED"}
						""".formatted(baseStart)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("BOOKED"))
				.andExpect(jsonPath("$.totalAmount").value(5001.50))
				.andExpect(jsonPath("$.endDate").value(baseStart.plusDays(1).toString()));

		// Day after updated range [baseStart, baseStart+1] is baseStart+2 -> succeeds!
		MvcResult res2 = mockMvc.perform(post("/books?vehicleid=" + TEST_VEHICLE_ID)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token202)
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"startDate": "%s", "durationDays": 1}
						""".formatted(baseStart.plusDays(2))))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.totalAmount").value(2500.75))
				.andReturn();
		int booking2Id = objectMapper.readTree(res2.getResponse().getContentAsString()).get("id").asInt();
		createdIds.add(booking2Id);

		// Cancelling booking2 frees baseStart+2 so another customer can book that date
		mockMvc.perform(post("/books/" + booking2Id + "/cancel")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token202))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CANCELLED"));

		MvcResult res3 = mockMvc.perform(post("/books?vehicleid=" + TEST_VEHICLE_ID)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token101)
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"startDate": "%s", "durationDays": 1}
						""".formatted(baseStart.plusDays(2))))
				.andExpect(status().isCreated())
				.andReturn();
		createdIds.add(objectMapper.readTree(res3.getResponse().getContentAsString()).get("id").asInt());
	}

	@Test
	void preventsSimultaneousOverlappingBookingsForSameVehicle() throws Exception {
		int threads = 4;
		LocalDate concurrentStart = LocalDate.now().plusDays(60);
		CountDownLatch ready = new CountDownLatch(threads);
		CountDownLatch startGate = new CountDownLatch(1);
		ExecutorService pool = Executors.newFixedThreadPool(threads);

		List<Future<Integer>> futures = new ArrayList<>();
		for (int i = 0; i < threads; i++) {
			final int customerId = 300 + i;
			final String token = makeToken(customerId, "CUSTOMER");
			futures.add(pool.submit(() -> {
				ready.countDown();
				startGate.await(5, TimeUnit.SECONDS);
				MvcResult result = mockMvc.perform(post("/books?vehicleid=" + TEST_VEHICLE_ID)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"startDate": "%s", "durationDays": 2}
								""".formatted(concurrentStart)))
						.andReturn();
				int httpStatus = result.getResponse().getStatus();
				if (httpStatus == 201) {
					int id = objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asInt();
					createdIds.add(id);
				}
				return httpStatus;
			}));
		}

		assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
		startGate.countDown();

		List<Integer> statuses = new ArrayList<>();
		for (Future<Integer> f : futures) {
			statuses.add(f.get(15, TimeUnit.SECONDS));
		}
		pool.shutdownNow();

		long createdCount = statuses.stream().filter(s -> s == 201).count();
		long conflictCount = statuses.stream().filter(s -> s == 409).count();

		assertThat(createdCount).isEqualTo(1);
		assertThat(conflictCount).isEqualTo(threads - 1);
	}
}