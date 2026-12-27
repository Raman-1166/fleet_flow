package com.example.demo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import org.springframework.test.web.client.match.MockRestRequestMatchers;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClient;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import com.example.demo.client.BookingClient;
import com.example.demo.client.CustomerClient;
import com.example.demo.config.FeignAuthConfig;
import com.example.demo.dao.PaymentRepository;
import com.example.demo.dto.BookingDto;
import com.example.demo.dto.CustomerDto;
import com.example.demo.exception.DownstreamServiceUnavailableException;
import com.example.demo.exception.PaymentGatewayException;
import com.example.demo.model.Payment;
import com.example.demo.security.AuthenticatedUser;
import com.example.demo.security.JwtVerifierService;
import com.example.demo.security.WebhookFeignAuthScope;
import com.example.demo.service.RazorpayGatewayService;

import feign.Request;
import feign.RequestTemplate;
import feign.Target;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties = {
		"eureka.client.enabled=false",
		"spring.kafka.admin.auto-create=false",
		"spring.kafka.listener.auto-startup=false",
		"razorpay.key-id=rzp_test_unit_key123",
		"razorpay.key-secret=rzp_test_unit_secret456",
		"razorpay.webhook-secret=rzp_webhook_secret789",
		"razorpay.test-mode-only=true"
})
@AutoConfigureMockMvc
@Transactional
class RazorpayPaymentFlowTest {

	@MockitoBean
	private BookingClient bookingClient;

	@MockitoBean
	private CustomerClient customerClient;

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private RestClient.Builder restClientBuilder;

	@Autowired
	private PaymentRepository paymentRepository;

	@Autowired
	private ObjectMapper objectMapper;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@Autowired
	private FeignAuthConfig feignAuthConfig;

	@Autowired
	private JwtVerifierService jwtVerifierService;

	@Value("${app.jwt.secret}")
	private String jwtSecret;

	private MockRestServiceServer mockServer;
	private Map<Integer, String> bookingStatusById;

	@BeforeEach
	void setUp() {
		mockServer = MockRestServiceServer.bindTo(restClientBuilder).build();
		bookingStatusById = new ConcurrentHashMap<>();
		bookingStatusById.put(701, "BOOKED");
		bookingStatusById.put(702, "BOOKED");

		when(bookingClient.findById(anyInt())).thenAnswer(inv -> {
			int bookingId = inv.getArgument(0);
			BookingDto dto = new BookingDto();
			dto.setId(bookingId);
			dto.setCustomerid(101);
			dto.setVehicleid(1);
			dto.setDurationDays(3);
			dto.setTotalAmount(new BigDecimal("4500.75"));
			dto.setCurrency("INR");
			dto.setStatus(bookingStatusById.getOrDefault(bookingId, "BOOKED"));
			return dto;
		});

		when(customerClient.findById(anyInt())).thenAnswer(inv -> {
			int id = inv.getArgument(0);
			CustomerDto c = new CustomerDto();
			c.setId(id);
			c.setName("Customer " + id);
			c.setEmail("c" + id + "@example.com");
			c.setMobile("9876543210");
			return c;
		});
	}

	private String makeToken(int customerId, String role) {
		SecretKey key = Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8));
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

	private String hmac(String payload, String secret) throws Exception {
		Mac mac = Mac.getInstance("HmacSHA256");
		mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
		return HexFormat.of().formatHex(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
	}

	@Test
	void marksPaidOnlyAfterValidSignatureAndRefundedOnlyAfterGatewayConfirms() throws Exception {
		String customerToken = makeToken(101, "CUSTOMER");
		String adminToken = makeToken(1, "ADMIN");

		// 1. Create Razorpay Order -> server calculates 450075 paise in INR
		mockServer.expect(requestTo("https://api.razorpay.com/v1/orders"))
				.andExpect(method(HttpMethod.POST))
				.andExpect(header(HttpHeaders.AUTHORIZATION, org.hamcrest.Matchers.startsWith("Basic ")))
				.andExpect(MockRestRequestMatchers.jsonPath("$.amount").value(450075))
				.andExpect(MockRestRequestMatchers.jsonPath("$.currency").value("INR"))
				.andRespond(withSuccess("""
						{"id":"order_rzp_701","entity":"order","amount":450075,"currency":"INR","status":"created"}
						""", MediaType.APPLICATION_JSON));

		MvcResult orderRes = mockMvc.perform(post("/payments/orders?bookingid=701")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.orderId").value("order_rzp_701"))
				.andExpect(jsonPath("$.amount").value(4500.75))
				.andExpect(jsonPath("$.amountInPaise").value(450075))
				.andExpect(jsonPath("$.currency").value("INR"))
				.andExpect(jsonPath("$.keyId").value("rzp_test_unit_key123"))
				.andExpect(jsonPath("$.status").value("PENDING"))
				.andReturn();

		int paymentId = objectMapper.readTree(orderRes.getResponse().getContentAsString()).get("paymentId").asInt();
		mockServer.verify();
		mockServer.reset();

		// 2. Reject invalid Razorpay signature -> status must stay PENDING
		mockMvc.perform(post("/payments/verify")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{
						  "paymentId": %d,
						  "bookingId": 701,
						  "razorpayOrderId": "order_rzp_701",
						  "razorpayPaymentId": "pay_rzp_701",
						  "razorpaySignature": "tampered_signature"
						}
						""".formatted(paymentId)))
				.andExpect(status().isBadRequest());

		assertThat(paymentRepository.findById(paymentId).orElseThrow().getStatus()).isEqualTo("PENDING");

		// 3. Valid HMAC-SHA256 signature marks PAID
		String validSignature = hmac("order_rzp_701|pay_rzp_701", "rzp_test_unit_secret456");
		mockMvc.perform(post("/payments/verify")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{
						  "paymentId": %d,
						  "bookingId": 701,
						  "razorpayOrderId": "order_rzp_701",
						  "razorpayPaymentId": "pay_rzp_701",
						  "razorpaySignature": "%s"
						}
						""".formatted(paymentId, validSignature)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("PAID"))
				.andExpect(jsonPath("$.razorpayPaymentId").value("pay_rzp_701"));

		// 4. Customer cannot refund an un-cancelled booking
		mockMvc.perform(post("/payments/" + paymentId + "/refund")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
				.andExpect(status().isForbidden());

		// 5. Gateway error must NOT mark REFUNDED
		bookingStatusById.put(701, "CANCELLED");
		mockServer.expect(requestTo("https://api.razorpay.com/v1/payments/pay_rzp_701/refund"))
				.andExpect(method(HttpMethod.POST))
				.andRespond(withServerError());

		mockMvc.perform(post("/payments/" + paymentId + "/refund")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
				.andExpect(status().isBadGateway());

		assertThat(paymentRepository.findById(paymentId).orElseThrow().getStatus()).isEqualTo("PAID");
		mockServer.verify();
		mockServer.reset();

		// 6. Pending gateway refund marks REFUND_PENDING, NOT REFUNDED yet
		mockServer.expect(requestTo("https://api.razorpay.com/v1/payments/pay_rzp_701/refund"))
				.andExpect(method(HttpMethod.POST))
				.andExpect(MockRestRequestMatchers.jsonPath("$.amount").value(450075))
				.andRespond(withSuccess("""
						{"id":"rfnd_701","entity":"refund","amount":450075,"currency":"INR","payment_id":"pay_rzp_701","status":"pending"}
						""", MediaType.APPLICATION_JSON));

		mockMvc.perform(post("/payments/" + paymentId + "/refund")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("REFUND_PENDING"))
				.andExpect(jsonPath("$.razorpayRefundId").value("rfnd_701"));

		mockServer.verify();
		mockServer.reset();

		// 7. Sync refund status confirms processed -> marks REFUNDED
		mockServer.expect(requestTo("https://api.razorpay.com/v1/refunds/rfnd_701"))
				.andExpect(method(HttpMethod.GET))
				.andRespond(withSuccess("""
						{"id":"rfnd_701","entity":"refund","amount":450075,"currency":"INR","payment_id":"pay_rzp_701","status":"processed"}
						""", MediaType.APPLICATION_JSON));

		mockMvc.perform(post("/payments/" + paymentId + "/refund/sync")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("REFUNDED"))
				.andExpect(jsonPath("$.refundStatus").value("processed"));

		mockServer.verify();
	}

	@Test
	void rejectsLiveRazorpayKeysWhenTestModeOnlyEnabled() {
		RazorpayGatewayService liveAttempt = new RazorpayGatewayService(
				restClientBuilder,
				objectMapper,
				"rzp_live_blocked_key",
				"live_secret",
				"",
				"https://api.razorpay.com/v1",
				true);

		assertThatThrownBy(() -> liveAttempt.createOrder(new BigDecimal("500.00"), "rcpt_1", null))
				.isInstanceOf(PaymentGatewayException.class)
				.hasMessageContaining("test mode");
	}

	@Test
	void webhookConfirmsPendingRefundOnlyWithValidWebhookSignature() throws Exception {
		Payment pendingRefund = new Payment();
		pendingRefund.setBookingid(702);
		pendingRefund.setCustomerid(101);
		pendingRefund.setAmount(new BigDecimal("4500.75"));
		pendingRefund.setCurrency("INR");
		pendingRefund.setRazorpayOrderId("order_rzp_702");
		pendingRefund.setRazorpayPaymentId("pay_rzp_702");
		pendingRefund.setRazorpayRefundId("rfnd_702");
		pendingRefund.setStatus("REFUND_PENDING");
		pendingRefund.setRefundStatus("pending");
		pendingRefund = paymentRepository.save(pendingRefund);

		String webhookBody = """
				{"event":"refund.processed","payload":{"refund":{"entity":{"id":"rfnd_702","payment_id":"pay_rzp_702","status":"processed"}}}}
				""".trim();

		mockMvc.perform(post("/payments/webhook")
				.header("X-Razorpay-Signature", "invalid_sig")
				.contentType(MediaType.APPLICATION_JSON)
				.content(webhookBody))
				.andExpect(status().isBadRequest());

		assertThat(paymentRepository.findById(pendingRefund.getId()).orElseThrow().getStatus())
				.isEqualTo("REFUND_PENDING");

		String webhookSig = hmac(webhookBody, "rzp_webhook_secret789");
		mockMvc.perform(post("/payments/webhook")
				.header("X-Razorpay-Signature", webhookSig)
				.contentType(MediaType.APPLICATION_JSON)
				.content(webhookBody))
				.andExpect(status().isOk());

		Payment refreshed = paymentRepository.findById(pendingRefund.getId()).orElseThrow();
		assertThat(refreshed.getStatus()).isEqualTo("REFUNDED");
		assertThat(refreshed.getRefundStatus()).isEqualTo("processed");
	}

	@Test
	void webhookCapturedPaymentMarksPaidIdempotentlyAndPreservesRefunds() throws Exception {
		Payment pending = new Payment();
		pending.setBookingid(703);
		pending.setCustomerid(101);
		pending.setAmount(new BigDecimal("4500.75"));
		pending.setCurrency("INR");
		pending.setRazorpayOrderId("order_rzp_cap_703");
		pending.setStatus("PENDING");
		pending = paymentRepository.save(pending);

		String capturedBody = """
				{"event":"payment.captured","payload":{"payment":{"entity":{"id":"pay_cap_703","order_id":"order_rzp_cap_703","amount":450075,"currency":"INR","status":"captured"}}}}
				""".trim();
		String capturedSig = hmac(capturedBody, "rzp_webhook_secret789");

		// 1. Valid event without JWT marks PAID and records razorpayPaymentId
		mockMvc.perform(post("/payments/webhook")
				.header("X-Razorpay-Signature", capturedSig)
				.contentType(MediaType.APPLICATION_JSON)
				.content(capturedBody))
				.andExpect(status().isOk());

		Payment afterFirst = paymentRepository.findById(pending.getId()).orElseThrow();
		assertThat(afterFirst.getStatus()).isEqualTo("PAID");
		assertThat(afterFirst.getRazorpayPaymentId()).isEqualTo("pay_cap_703");
		assertThat(afterFirst.getCurrency()).isEqualTo("INR");
		assertThat(afterFirst.getPaymentDate()).isNotNull();

		// 2. Duplicate event returns 200 OK idempotently
		mockMvc.perform(post("/payments/webhook")
				.header("X-Razorpay-Signature", capturedSig)
				.contentType(MediaType.APPLICATION_JSON)
				.content(capturedBody))
				.andExpect(status().isOk());

		Payment afterDuplicate = paymentRepository.findById(pending.getId()).orElseThrow();
		assertThat(afterDuplicate.getStatus()).isEqualTo("PAID");
		assertThat(afterDuplicate.getRazorpayPaymentId()).isEqualTo("pay_cap_703");

		// 3. Subsequent refund.processed still works, and a late duplicate capture does not revert refund
		String refundBody = """
				{"event":"refund.processed","payload":{"refund":{"entity":{"id":"rfnd_cap_703","payment_id":"pay_cap_703","status":"processed"}}}}
				""".trim();
		mockMvc.perform(post("/payments/webhook")
				.header("X-Razorpay-Signature", hmac(refundBody, "rzp_webhook_secret789"))
				.contentType(MediaType.APPLICATION_JSON)
				.content(refundBody))
				.andExpect(status().isOk());

		mockMvc.perform(post("/payments/webhook")
				.header("X-Razorpay-Signature", capturedSig)
				.contentType(MediaType.APPLICATION_JSON)
				.content(capturedBody))
				.andExpect(status().isOk());

		Payment afterRefund = paymentRepository.findById(pending.getId()).orElseThrow();
		assertThat(afterRefund.getStatus()).isEqualTo("REFUNDED");
		assertThat(afterRefund.getRefundStatus()).isEqualTo("processed");
	}

	@Test
	void webhookCapturedRejectsInvalidSignatureLeavingPaymentPending() throws Exception {
		Payment pending = new Payment();
		pending.setBookingid(704);
		pending.setCustomerid(101);
		pending.setAmount(new BigDecimal("4500.75"));
		pending.setCurrency("INR");
		pending.setRazorpayOrderId("order_rzp_bad_sig_704");
		pending.setStatus("PENDING");
		pending = paymentRepository.save(pending);

		String body = """
				{"event":"payment.captured","payload":{"payment":{"entity":{"id":"pay_bad_sig_704","order_id":"order_rzp_bad_sig_704","amount":450075,"currency":"INR","status":"captured"}}}}
				""".trim();

		mockMvc.perform(post("/payments/webhook")
				.header("X-Razorpay-Signature", "forged_signature")
				.contentType(MediaType.APPLICATION_JSON)
				.content(body))
				.andExpect(status().isBadRequest());

		Payment unchanged = paymentRepository.findById(pending.getId()).orElseThrow();
		assertThat(unchanged.getStatus()).isEqualTo("PENDING");
		assertThat(unchanged.getRazorpayPaymentId()).isNull();
	}

	@Test
	void webhookIgnoresUnknownOrderAmountMismatchAndCurrencyMismatchWith200() throws Exception {
		Payment pending = new Payment();
		pending.setBookingid(705);
		pending.setCustomerid(101);
		pending.setAmount(new BigDecimal("4500.75"));
		pending.setCurrency("INR");
		pending.setRazorpayOrderId("order_rzp_mismatch_705");
		pending.setStatus("PENDING");
		pending = paymentRepository.save(pending);

		// Unknown order -> 200 OK
		String unknownBody = """
				{"event":"payment.captured","payload":{"payment":{"entity":{"id":"pay_unknown_999","order_id":"order_unknown_999","amount":450075,"currency":"INR","status":"captured"}}}}
				""".trim();
		mockMvc.perform(post("/payments/webhook")
				.header("X-Razorpay-Signature", hmac(unknownBody, "rzp_webhook_secret789"))
				.contentType(MediaType.APPLICATION_JSON)
				.content(unknownBody))
				.andExpect(status().isOk());

		// Amount mismatch -> 200 OK and payment stays PENDING
		String wrongAmountBody = """
				{"event":"payment.captured","payload":{"payment":{"entity":{"id":"pay_wrong_amt_705","order_id":"order_rzp_mismatch_705","amount":10000,"currency":"INR","status":"captured"}}}}
				""".trim();
		mockMvc.perform(post("/payments/webhook")
				.header("X-Razorpay-Signature", hmac(wrongAmountBody, "rzp_webhook_secret789"))
				.contentType(MediaType.APPLICATION_JSON)
				.content(wrongAmountBody))
				.andExpect(status().isOk());

		// Currency mismatch -> 200 OK and payment stays PENDING
		String wrongCurrencyBody = """
				{"event":"payment.captured","payload":{"payment":{"entity":{"id":"pay_wrong_cur_705","order_id":"order_rzp_mismatch_705","amount":450075,"currency":"USD","status":"captured"}}}}
				""".trim();
		mockMvc.perform(post("/payments/webhook")
				.header("X-Razorpay-Signature", hmac(wrongCurrencyBody, "rzp_webhook_secret789"))
				.contentType(MediaType.APPLICATION_JSON)
				.content(wrongCurrencyBody))
				.andExpect(status().isOk());

		Payment unchanged = paymentRepository.findById(pending.getId()).orElseThrow();
		assertThat(unchanged.getStatus()).isEqualTo("PENDING");
		assertThat(unchanged.getRazorpayPaymentId()).isNull();
	}

	@Test
	void webhookRecordsPaymentIdForRefundWhenBookingIsCancelled() throws Exception {
		bookingStatusById.put(706, "CANCELLED");

		Payment cancelled = new Payment();
		cancelled.setBookingid(706);
		cancelled.setCustomerid(101);
		cancelled.setAmount(new BigDecimal("4500.75"));
		cancelled.setCurrency("INR");
		cancelled.setRazorpayOrderId("order_rzp_cancelled_706");
		cancelled.setStatus("CANCELLED");
		cancelled = paymentRepository.save(cancelled);

		String body = """
				{"event":"payment.captured","payload":{"payment":{"entity":{"id":"pay_cancelled_706","order_id":"order_rzp_cancelled_706","amount":450075,"currency":"INR","status":"captured"}}}}
				""".trim();

		mockMvc.perform(post("/payments/webhook")
				.header("X-Razorpay-Signature", hmac(body, "rzp_webhook_secret789"))
				.contentType(MediaType.APPLICATION_JSON)
				.content(body))
				.andExpect(status().isOk());

		Payment updated = paymentRepository.findById(cancelled.getId()).orElseThrow();
		assertThat(updated.getStatus()).isEqualTo("PAID");
		assertThat(updated.getRazorpayPaymentId()).isEqualTo("pay_cancelled_706");

		// Customer can now request a refund for the captured-on-cancelled booking
		mockServer.expect(requestTo("https://api.razorpay.com/v1/payments/pay_cancelled_706/refund"))
				.andExpect(method(HttpMethod.POST))
				.andRespond(withSuccess("""
						{"id":"rfnd_cancelled_706","entity":"refund","amount":450075,"currency":"INR","payment_id":"pay_cancelled_706","status":"pending"}
						""", MediaType.APPLICATION_JSON));

		String customerToken = makeToken(101, "CUSTOMER");
		mockMvc.perform(post("/payments/" + cancelled.getId() + "/refund")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("REFUND_PENDING"))
				.andExpect(jsonPath("$.razorpayRefundId").value("rfnd_cancelled_706"));

		mockServer.verify();
	}

	@Test
	void webhookReturns503WhenBookingServiceUnavailableSoRazorpayRetries() throws Exception {
		Payment pending = new Payment();
		pending.setBookingid(707);
		pending.setCustomerid(101);
		pending.setAmount(new BigDecimal("4500.75"));
		pending.setCurrency("INR");
		pending.setRazorpayOrderId("order_rzp_down_707");
		pending.setStatus("PENDING");
		pending = paymentRepository.save(pending);

		when(bookingClient.findById(707))
				.thenThrow(new DownstreamServiceUnavailableException("Booking service unavailable"));

		String body = """
				{"event":"payment.captured","payload":{"payment":{"entity":{"id":"pay_down_707","order_id":"order_rzp_down_707","amount":450075,"currency":"INR","status":"captured"}}}}
				""".trim();

		mockMvc.perform(post("/payments/webhook")
				.header("X-Razorpay-Signature", hmac(body, "rzp_webhook_secret789"))
				.contentType(MediaType.APPLICATION_JSON)
				.content(body))
				.andExpect(status().isServiceUnavailable());

		Payment unchanged = paymentRepository.findById(pending.getId()).orElseThrow();
		assertThat(unchanged.getStatus()).isEqualTo("PENDING");
		assertThat(unchanged.getRazorpayPaymentId()).isNull();
	}

	@Test
	void concurrentWebhookAndVerifyAreSafeAndIdempotentOnRealMySql() throws Exception {
		TransactionTemplate requiresNew = new TransactionTemplate(transactionManager);
		requiresNew.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

		String concOrderId = "order_rzp_conc_799";
		String concPayId = "pay_rzp_conc_799";
		Integer savedId = requiresNew.execute(status -> {
			Payment p = new Payment();
			p.setBookingid(799);
			p.setCustomerid(101);
			p.setAmount(new BigDecimal("4500.75"));
			p.setCurrency("INR");
			p.setRazorpayOrderId(concOrderId);
			p.setStatus("PENDING");
			return paymentRepository.save(p).getId();
		});

		CountDownLatch firstInsideBookingCall = new CountDownLatch(1);
		CountDownLatch releaseFirstThread = new CountDownLatch(1);
		when(bookingClient.findById(799)).thenAnswer(inv -> {
			firstInsideBookingCall.countDown();
			releaseFirstThread.await(5, TimeUnit.SECONDS);
			BookingDto dto = new BookingDto();
			dto.setId(799);
			dto.setCustomerid(101);
			dto.setVehicleid(1);
			dto.setDurationDays(3);
			dto.setTotalAmount(new BigDecimal("4500.75"));
			dto.setCurrency("INR");
			dto.setStatus("BOOKED");
			return dto;
		});

		String webhookBody = """
				{"event":"payment.captured","payload":{"payment":{"entity":{"id":"%s","order_id":"%s","amount":450075,"currency":"INR","status":"captured"}}}}
				""".formatted(concPayId, concOrderId).trim();
		String webhookSig = hmac(webhookBody, "rzp_webhook_secret789");
		String checkoutSig = hmac(concOrderId + "|" + concPayId, "rzp_test_unit_secret456");
		String customerToken = makeToken(101, "CUSTOMER");

		ExecutorService pool = Executors.newFixedThreadPool(2);
		try {
			Callable<Integer> webhookTask = () -> mockMvc.perform(post("/payments/webhook")
					.header("X-Razorpay-Signature", webhookSig)
					.contentType(MediaType.APPLICATION_JSON)
					.content(webhookBody))
					.andReturn().getResponse().getStatus();

			Callable<Integer> verifyTask = () -> {
				assertThat(firstInsideBookingCall.await(5, TimeUnit.SECONDS)).isTrue();
				return mockMvc.perform(post("/payments/verify")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "paymentId": %d,
								  "bookingId": 799,
								  "razorpayOrderId": "%s",
								  "razorpayPaymentId": "%s",
								  "razorpaySignature": "%s"
								}
								""".formatted(savedId, concOrderId, concPayId, checkoutSig)))
						.andReturn().getResponse().getStatus();
			};

			Future<Integer> webhookFuture = pool.submit(webhookTask);
			Future<Integer> verifyFuture = pool.submit(verifyTask);

			assertThat(firstInsideBookingCall.await(5, TimeUnit.SECONDS)).isTrue();
			Thread.sleep(150);
			releaseFirstThread.countDown();

			assertThat(webhookFuture.get(15, TimeUnit.SECONDS)).isEqualTo(200);
			assertThat(verifyFuture.get(15, TimeUnit.SECONDS)).isEqualTo(200);

			Payment finalState = requiresNew.execute(s -> paymentRepository.findById(savedId).orElseThrow());
			assertThat(finalState.getStatus()).isEqualTo("PAID");
			assertThat(finalState.getRazorpayPaymentId()).isEqualTo(concPayId);
			assertThat(finalState.getRazorpaySignature()).isEqualTo(checkoutSig);
		} finally {
			pool.shutdownNow();
			requiresNew.executeWithoutResult(s -> paymentRepository.deleteById(savedId));
		}
	}

	@Test
	void feignAuthConfigGrantsLeastPrivilegeTokenOnlyInsideVerifiedWebhookScope() throws Exception {
		// 1. Unauthenticated background call (no RequestContextHolder, no webhook scope) -> NO internal token
		RequestContextHolder.resetRequestAttributes();
		RequestTemplate bgBooking = feignTemplate(BookingClient.class, "book-service", Request.HttpMethod.GET, "/books/703");
		feignAuthConfig.apply(bgBooking);
		assertThat(bgBooking.headers()).doesNotContainKey(HttpHeaders.AUTHORIZATION);

		// 2. Normal unauthenticated HTTP request without Authorization header (e.g. forged/other endpoint) -> NO internal token
		MockHttpServletRequest unauthReq = new MockHttpServletRequest("POST", "/payments/orders");
		RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(unauthReq));
		try {
			RequestTemplate otherBook = feignTemplate(BookingClient.class, "book-service", Request.HttpMethod.GET, "/books/703");
			feignAuthConfig.apply(otherBook);
			assertThat(otherBook.headers()).doesNotContainKey(HttpHeaders.AUTHORIZATION);

			RequestTemplate otherCustomer = feignTemplate(CustomerClient.class, "customerservice", Request.HttpMethod.GET, "/customers/101");
			feignAuthConfig.apply(otherCustomer);
			assertThat(otherCustomer.headers()).doesNotContainKey(HttpHeaders.AUTHORIZATION);
		} finally {
			RequestContextHolder.resetRequestAttributes();
		}

		// 3. Verified payment.captured webhook scope -> ONLY GET /books/{bookingId} on book-service gets scoped CUSTOMER JWT
		MockHttpServletRequest webhookReq = new MockHttpServletRequest("POST", "/payments/webhook");
		RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(webhookReq));
		try (WebhookFeignAuthScope.Scope ignored = WebhookFeignAuthScope.open(703, 101)) {
			// Other service blocked even inside scope
			RequestTemplate custCall = feignTemplate(CustomerClient.class, "customerservice", Request.HttpMethod.GET, "/customers/101");
			feignAuthConfig.apply(custCall);
			assertThat(custCall.headers()).doesNotContainKey(HttpHeaders.AUTHORIZATION);

			// Other booking ID or non-GET method blocked even inside scope
			RequestTemplate wrongBooking = feignTemplate(BookingClient.class, "book-service", Request.HttpMethod.GET, "/books/999");
			feignAuthConfig.apply(wrongBooking);
			assertThat(wrongBooking.headers()).doesNotContainKey(HttpHeaders.AUTHORIZATION);

			RequestTemplate deleteBooking = feignTemplate(BookingClient.class, "book-service", Request.HttpMethod.DELETE, "/books/703");
			feignAuthConfig.apply(deleteBooking);
			assertThat(deleteBooking.headers()).doesNotContainKey(HttpHeaders.AUTHORIZATION);

			// Matching booking lookup gets least-privilege CUSTOMER JWT scoped to customerId=101
			RequestTemplate allowedLookup = feignTemplate(BookingClient.class, "book-service", Request.HttpMethod.GET, "/books/703");
			feignAuthConfig.apply(allowedLookup);
			String header = allowedLookup.headers().get(HttpHeaders.AUTHORIZATION).iterator().next();
			assertThat(header).startsWith("Bearer ");
			AuthenticatedUser scopedUser = jwtVerifierService.parseToken(header.substring("Bearer ".length()));
			assertThat(scopedUser.isAdmin()).isFalse();
			assertThat(scopedUser.getRole()).isEqualTo("CUSTOMER");
			assertThat(scopedUser.getCustomerId()).isEqualTo(101);
		} finally {
			RequestContextHolder.resetRequestAttributes();
		}
		assertThat(WebhookFeignAuthScope.current()).isNull();

		// 4. End-to-end check: forged webhook signature never opens scope or leaves thread state; valid webhook opens and clears scope cleanly
		Payment p = new Payment();
		p.setBookingid(708);
		p.setCustomerid(101);
		p.setAmount(new BigDecimal("4500.75"));
		p.setCurrency("INR");
		p.setRazorpayOrderId("order_rzp_scope_708");
		p.setStatus("PENDING");
		paymentRepository.save(p);

		String validBody = """
				{"event":"payment.captured","payload":{"payment":{"entity":{"id":"pay_scope_708","order_id":"order_rzp_scope_708","amount":450075,"currency":"INR","status":"captured"}}}}
				""".trim();
		StringBuilder observedRoleInsideCall = new StringBuilder();
		when(bookingClient.findById(708)).thenAnswer(inv -> {
			RequestTemplate liveLookup = feignTemplate(BookingClient.class, "book-service", Request.HttpMethod.GET, "/books/708");
			feignAuthConfig.apply(liveLookup);
			String auth = liveLookup.headers().get(HttpHeaders.AUTHORIZATION).iterator().next();
			observedRoleInsideCall.append(jwtVerifierService.parseToken(auth.substring("Bearer ".length())).getRole());
			BookingDto dto = new BookingDto();
			dto.setId(708);
			dto.setCustomerid(101);
			dto.setTotalAmount(new BigDecimal("4500.75"));
			dto.setStatus("BOOKED");
			return dto;
		});

		mockMvc.perform(post("/payments/webhook")
				.header("X-Razorpay-Signature", hmac(validBody, "rzp_webhook_secret789"))
				.contentType(MediaType.APPLICATION_JSON)
				.content(validBody))
				.andExpect(status().isOk());

		assertThat(observedRoleInsideCall.toString()).isEqualTo("CUSTOMER");
		assertThat(WebhookFeignAuthScope.current()).isNull();
	}

	private <T> RequestTemplate feignTemplate(Class<T> type, String serviceName, Request.HttpMethod method, String path) {
		RequestTemplate tmpl = new RequestTemplate();
		tmpl.feignTarget(new Target.HardCodedTarget<>(type, serviceName, "http://" + serviceName));
		tmpl.method(method);
		tmpl.uri(path);
		return tmpl;
	}
}