package com.example.demo.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import com.example.demo.exception.PaymentGatewayException;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Service
public class RazorpayGatewayService {

	public record RazorpayOrderResult(String id, long amountPaise, String currency, String status) {}

	public record RazorpayRefundResult(String id, String status, long amountPaise, String currency) {}

	private static final String CURRENCY_INR = "INR";

	private final RestClient.Builder restClientBuilder;
	private final ObjectMapper objectMapper;
	private final String keyId;
	private final String keySecret;
	private final String webhookSecret;
	private final String baseUrl;
	private final boolean testModeOnly;

	public RazorpayGatewayService(
			RestClient.Builder restClientBuilder,
			ObjectMapper objectMapper,
			@Value("${razorpay.key-id:}") String keyId,
			@Value("${razorpay.key-secret:}") String keySecret,
			@Value("${razorpay.webhook-secret:}") String webhookSecret,
			@Value("${razorpay.base-url:https://api.razorpay.com/v1}") String baseUrl,
			@Value("${razorpay.test-mode-only:true}") boolean testModeOnly) {
		this.restClientBuilder = restClientBuilder;
		this.objectMapper = objectMapper;
		this.keyId = keyId != null ? keyId.trim() : "";
		this.keySecret = keySecret != null ? keySecret.trim() : "";
		this.webhookSecret = webhookSecret != null ? webhookSecret.trim() : "";
		this.baseUrl = normalizeBaseUrl(baseUrl);
		this.testModeOnly = testModeOnly;
	}

	public String getKeyId() {
		requireConfiguredCredentials();
		return keyId;
	}

	public long toPaise(BigDecimal amountInr) {
		if (amountInr == null || amountInr.compareTo(BigDecimal.ZERO) <= 0) {
			throw new IllegalArgumentException("Payment amount in INR must be positive.");
		}
		long paise = amountInr.multiply(BigDecimal.valueOf(100))
				.setScale(0, RoundingMode.HALF_UP)
				.longValueExact();
		if (paise < 100) {
			throw new IllegalArgumentException("Payment amount must be at least 1.00 INR (100 paise) for Razorpay.");
		}
		return paise;
	}

	public RazorpayOrderResult createOrder(BigDecimal amountInr, String receipt, Map<String, String> notes) {
		requireConfiguredCredentials();
		long amountPaise = toPaise(amountInr);

		Map<String, Object> payload = new LinkedHashMap<>();
		payload.put("amount", amountPaise);
		payload.put("currency", CURRENCY_INR);
		payload.put("receipt", truncateReceipt(receipt));
		if (notes != null && !notes.isEmpty()) {
			payload.put("notes", notes);
		}

		JsonNode json = postJson("/orders", payload, null);
		String id = textOrNull(json, "id");
		if (id == null || id.isBlank()) {
			throw new PaymentGatewayException("Razorpay order creation response missing order ID.");
		}
		long returnedAmount = json.hasNonNull("amount") ? json.get("amount").asLong() : amountPaise;
		String currency = textOrDefault(json, "currency", CURRENCY_INR);
		String status = textOrDefault(json, "status", "created");
		return new RazorpayOrderResult(id, returnedAmount, currency, status);
	}

	public boolean verifyCheckoutSignature(String razorpayOrderId, String razorpayPaymentId, String razorpaySignature) {
		requireConfiguredCredentials();
		if (isBlank(razorpayOrderId) || isBlank(razorpayPaymentId) || isBlank(razorpaySignature)) {
			return false;
		}
		String expected = hmacSha256Hex(razorpayOrderId.trim() + "|" + razorpayPaymentId.trim(), keySecret);
		byte[] expectedBytes = expected.getBytes(StandardCharsets.UTF_8);
		byte[] providedBytes = razorpaySignature.trim().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8);
		return MessageDigest.isEqual(expectedBytes, providedBytes);
	}

	public boolean verifyWebhookSignature(String rawBody, String signatureHeader) {
		if (isBlank(webhookSecret)) {
			throw new PaymentGatewayException("Razorpay webhook secret is not configured on the server.");
		}
		if (rawBody == null || isBlank(signatureHeader)) {
			return false;
		}
		String expected = hmacSha256Hex(rawBody, webhookSecret);
		byte[] expectedBytes = expected.getBytes(StandardCharsets.UTF_8);
		byte[] providedBytes = signatureHeader.trim().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8);
		return MessageDigest.isEqual(expectedBytes, providedBytes);
	}

	public RazorpayRefundResult createRefund(
			String razorpayPaymentId,
			BigDecimal amountInr,
			String receipt,
			String idempotencyKey) {
		requireConfiguredCredentials();
		if (isBlank(razorpayPaymentId)) {
			throw new IllegalArgumentException("razorpayPaymentId is required for refund.");
		}
		long amountPaise = toPaise(amountInr);

		Map<String, Object> payload = new LinkedHashMap<>();
		payload.put("amount", amountPaise);
		payload.put("speed", "normal");
		payload.put("receipt", truncateReceipt(receipt));

		Map<String, String> extraHeaders = new LinkedHashMap<>();
		if (!isBlank(idempotencyKey)) {
			extraHeaders.put("X-Refund-Idempotency", idempotencyKey);
		}

		JsonNode json = postJson("/payments/" + razorpayPaymentId.trim() + "/refund", payload, extraHeaders);
		return parseRefundResult(json, amountPaise);
	}

	public RazorpayRefundResult fetchRefundStatus(String razorpayRefundId) {
		requireConfiguredCredentials();
		if (isBlank(razorpayRefundId)) {
			throw new IllegalArgumentException("razorpayRefundId is required.");
		}
		JsonNode json = getJson("/refunds/" + razorpayRefundId.trim());
		return parseRefundResult(json, 0L);
	}

	private RazorpayRefundResult parseRefundResult(JsonNode json, long fallbackPaise) {
		String id = textOrNull(json, "id");
		String status = textOrNull(json, "status");
		if (isBlank(id) || isBlank(status)) {
			throw new PaymentGatewayException("Razorpay refund response missing id or status.");
		}
		long amount = json.hasNonNull("amount") ? json.get("amount").asLong() : fallbackPaise;
		String currency = textOrDefault(json, "currency", CURRENCY_INR);
		return new RazorpayRefundResult(id, status.toLowerCase(Locale.ROOT), amount, currency);
	}

	private JsonNode postJson(String path, Object body, Map<String, String> extraHeaders) {
		try {
			String serializedBody = objectMapper.writeValueAsString(body);
			RestClient client = restClientBuilder.build();
			RestClient.RequestBodySpec spec = client.post()
					.uri(baseUrl + path)
					.header(HttpHeaders.AUTHORIZATION, basicAuthHeader())
					.contentType(MediaType.APPLICATION_JSON);
			if (extraHeaders != null) {
				for (Map.Entry<String, String> entry : extraHeaders.entrySet()) {
					spec.header(entry.getKey(), entry.getValue());
				}
			}
			String responseBody = spec.body(serializedBody).retrieve().body(String.class);
			return parseJson(responseBody);
		} catch (RestClientResponseException ex) {
			throw new PaymentGatewayException("Razorpay request failed with status " + ex.getStatusCode().value() + ".");
		} catch (RestClientException ex) {
			throw new PaymentGatewayException("Unable to reach Razorpay gateway.");
		} catch (JacksonException ex) {
			throw new PaymentGatewayException("Failed to process Razorpay payload.");
		}
	}

	private JsonNode getJson(String path) {
		try {
			RestClient client = restClientBuilder.build();
			String responseBody = client.get()
					.uri(baseUrl + path)
					.header(HttpHeaders.AUTHORIZATION, basicAuthHeader())
					.retrieve()
					.body(String.class);
			return parseJson(responseBody);
		} catch (RestClientResponseException ex) {
			throw new PaymentGatewayException("Razorpay request failed with status " + ex.getStatusCode().value() + ".");
		} catch (RestClientException ex) {
			throw new PaymentGatewayException("Unable to reach Razorpay gateway.");
		}
	}

	private JsonNode parseJson(String raw) {
		if (isBlank(raw)) {
			throw new PaymentGatewayException("Empty response received from Razorpay gateway.");
		}
		try {
			return objectMapper.readTree(raw);
		} catch (JacksonException ex) {
			throw new PaymentGatewayException("Invalid JSON response received from Razorpay gateway.");
		}
	}

	private void requireConfiguredCredentials() {
		if (isBlank(keyId) || isBlank(keySecret)) {
			throw new PaymentGatewayException(
					"Razorpay credentials (RAZORPAY_KEY_ID / RAZORPAY_KEY_SECRET) are not configured on the server.");
		}
		if (testModeOnly && !keyId.startsWith("rzp_test_")) {
			throw new PaymentGatewayException("Only Razorpay test mode keys (rzp_test_*) are permitted.");
		}
	}

	private String basicAuthHeader() {
		String raw = keyId + ":" + keySecret;
		return "Basic " + Base64.getEncoder().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
	}

	private String hmacSha256Hex(String payload, String secret) {
		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
			byte[] digest = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(digest);
		} catch (GeneralSecurityException ex) {
			throw new IllegalStateException("HMAC-SHA256 unavailable", ex);
		}
	}

	private String normalizeBaseUrl(String raw) {
		String url = raw != null ? raw.trim() : "https://api.razorpay.com/v1";
		while (url.endsWith("/")) {
			url = url.substring(0, url.length() - 1);
		}
		return url;
	}

	private String truncateReceipt(String receipt) {
		if (receipt == null) {
			return "rcpt";
		}
		return receipt.length() <= 40 ? receipt : receipt.substring(0, 40);
	}

	private String textOrNull(JsonNode node, String field) {
		return node != null && node.hasNonNull(field) ? node.get(field).asString() : null;
	}

	private String textOrDefault(JsonNode node, String field, String fallback) {
		String v = textOrNull(node, field);
		return v != null ? v : fallback;
	}

	private boolean isBlank(String value) {
		return value == null || value.isBlank();
	}
}