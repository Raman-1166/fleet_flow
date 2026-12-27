package com.example.demo.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.demo.client.BookingClient;
import com.example.demo.client.CustomerClient;
import com.example.demo.dao.PaymentRepository;
import com.example.demo.dto.BookingDto;
import com.example.demo.dto.PaymentResponse;
import com.example.demo.dto.RazorpayOrderResponseDto;
import com.example.demo.dto.VerifyPaymentRequest;
import com.example.demo.exception.BadRequestException;
import com.example.demo.exception.DownstreamServiceUnavailableException;
import com.example.demo.exception.ForbiddenOperationException;
import com.example.demo.exception.PaymentConflictException;
import com.example.demo.exception.PaymentGatewayException;
import com.example.demo.exception.ResourceNotFoundException;
import com.example.demo.model.Payment;
import com.example.demo.security.AuthenticatedUser;
import com.example.demo.security.WebhookFeignAuthScope;
import com.example.demo.service.RazorpayGatewayService.RazorpayOrderResult;
import com.example.demo.service.RazorpayGatewayService.RazorpayRefundResult;

import feign.FeignException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Service
public class PaymentService implements CancellationRefundHandler {

	private static final Logger log = LoggerFactory.getLogger(PaymentService.class);

	public static final String CURRENCY_INR = "INR";
	public static final String STATUS_PENDING = "PENDING";
	public static final String STATUS_PAID = "PAID";
	public static final String STATUS_CANCELLED = "CANCELLED";
	public static final String STATUS_REFUND_PENDING = "REFUND_PENDING";
	public static final String STATUS_REFUNDED = "REFUNDED";

	private final PaymentRepository paymentRepository;
	private final BookingClient bookingClient;
	private final CustomerClient customerClient;
	private final RazorpayGatewayService razorpayGateway;
	private final ObjectMapper objectMapper;

	public PaymentService(
			PaymentRepository paymentRepository,
			BookingClient bookingClient,
			CustomerClient customerClient,
			RazorpayGatewayService razorpayGateway,
			ObjectMapper objectMapper) {
		this.paymentRepository = paymentRepository;
		this.bookingClient = bookingClient;
		this.customerClient = customerClient;
		this.razorpayGateway = razorpayGateway;
		this.objectMapper = objectMapper;
	}

	public List<PaymentResponse> findAllAuthorized(AuthenticatedUser authUser) {
		List<Payment> items = authUser.isAdmin()
				? paymentRepository.findAll()
				: paymentRepository.findByCustomerid(authUser.getCustomerId());
		return items.stream().map(PaymentResponse::from).toList();
	}

	public Payment findByIdAuthorized(int id, AuthenticatedUser authUser) {
		Payment payment = paymentRepository.findById(id)
				.orElseThrow(() -> new ResourceNotFoundException("Payment #" + id + " not found."));
		enforceOwnerOrAdmin(payment, authUser);
		return payment;
	}

	public PaymentResponse findResponseByIdAuthorized(int id, AuthenticatedUser authUser) {
		return PaymentResponse.from(findByIdAuthorized(id, authUser));
	}

	public boolean existsByBookingOrCustomer(Integer bookingid, Integer customerid) {
		if (bookingid != null && paymentRepository.existsByBookingid(bookingid)) {
			return true;
		}
		return customerid != null && paymentRepository.existsByCustomerid(customerid);
	}

	@Transactional
	public Payment ensurePendingPaymentForBooking(int bookingId, AuthenticatedUser authUser) {
		BookingDto booking = fetchAndAuthorizeBooking(bookingId, authUser);
		validatePayableBooking(booking);

		int ownerCustomerId = booking.getCustomerid() > 0 ? booking.getCustomerid() : authUser.getCustomerId();
		verifyCustomerExists(ownerCustomerId);

		BigDecimal authoritativeAmount = requirePositiveAmount(booking.getTotalAmount(), bookingId);
		List<Payment> existing = paymentRepository.findByBookingid(bookingId);

		for (Payment item : existing) {
			if (STATUS_PAID.equalsIgnoreCase(item.getStatus())) {
				throw new PaymentConflictException("Booking #" + bookingId + " is already paid.");
			}
		}

		for (Payment item : existing) {
			if (STATUS_PENDING.equalsIgnoreCase(item.getStatus())) {
				item.setAmount(authoritativeAmount);
				item.setCurrency(CURRENCY_INR);
				item.setPaymentDate(LocalDate.now());
				return paymentRepository.save(item);
			}
		}

		Payment payment = new Payment();
		payment.setBookingid(bookingId);
		payment.setCustomerid(ownerCustomerId);
		payment.setAmount(authoritativeAmount);
		payment.setCurrency(CURRENCY_INR);
		payment.setStatus(STATUS_PENDING);
		payment.setPaymentDate(LocalDate.now());
		return paymentRepository.save(payment);
	}

	@Transactional
	public RazorpayOrderResponseDto createRazorpayOrder(int bookingId, AuthenticatedUser authUser) {
		BookingDto booking = fetchAndAuthorizeBooking(bookingId, authUser);
		validatePayableBooking(booking);

		int ownerCustomerId = booking.getCustomerid() > 0 ? booking.getCustomerid() : authUser.getCustomerId();
		verifyCustomerExists(ownerCustomerId);

		BigDecimal authoritativeAmount = requirePositiveAmount(booking.getTotalAmount(), bookingId);
		List<Payment> existing = paymentRepository.findByBookingid(bookingId);

		for (Payment item : existing) {
			if (STATUS_PAID.equalsIgnoreCase(item.getStatus())) {
				throw new PaymentConflictException("Booking #" + bookingId + " is already paid.");
			}
		}

		Payment target = null;
		for (Payment item : existing) {
			if (STATUS_PENDING.equalsIgnoreCase(item.getStatus())) {
				target = item;
				break;
			}
		}
		if (target == null) {
			target = new Payment();
			target.setBookingid(bookingId);
			target.setCustomerid(ownerCustomerId);
			target.setStatus(STATUS_PENDING);
		}
		target.setAmount(authoritativeAmount);
		target.setCurrency(CURRENCY_INR);
		target.setPaymentDate(LocalDate.now());
		target = paymentRepository.save(target);

		RazorpayOrderResult order = razorpayGateway.createOrder(
				authoritativeAmount,
				"booking_" + bookingId + "_pay_" + target.getId(),
				Map.of("bookingId", String.valueOf(bookingId), "paymentId", String.valueOf(target.getId())));

		target.setRazorpayOrderId(order.id());
		target.setStatus(STATUS_PENDING);
		target = paymentRepository.save(target);

		return new RazorpayOrderResponseDto(
				target.getId(),
				target.getBookingid(),
				order.id(),
				razorpayGateway.getKeyId(),
				authoritativeAmount,
				order.amountPaise(),
				CURRENCY_INR,
				target.getStatus());
	}

	@Transactional
	public Payment verifyRazorpayPayment(VerifyPaymentRequest req, AuthenticatedUser authUser) {
		Payment payment = paymentRepository.findFirstByRazorpayOrderIdOrderByIdAsc(req.getRazorpayOrderId().trim())
				.orElseThrow(() -> new ResourceNotFoundException(
						"No payment found for Razorpay order " + req.getRazorpayOrderId() + "."));

		if (req.getPaymentId() != null && req.getPaymentId() != payment.getId()) {
			throw new BadRequestException("razorpayOrderId does not match paymentId #" + req.getPaymentId() + ".");
		}
		if (req.getBookingId() != null && req.getBookingId() != payment.getBookingid()) {
			throw new BadRequestException("razorpayOrderId does not match bookingId #" + req.getBookingId() + ".");
		}

		enforceOwnerOrAdmin(payment, authUser);

		if (STATUS_REFUNDED.equalsIgnoreCase(payment.getStatus())
				|| STATUS_REFUND_PENDING.equalsIgnoreCase(payment.getStatus())) {
			throw new PaymentConflictException("Payment #" + payment.getId() + " has already been refunded.");
		}
		if (STATUS_CANCELLED.equalsIgnoreCase(payment.getStatus())) {
			throw new PaymentConflictException("Cannot verify payment for cancelled booking.");
		}

		boolean validSignature = razorpayGateway.verifyCheckoutSignature(
				payment.getRazorpayOrderId(),
				req.getRazorpayPaymentId(),
				req.getRazorpaySignature());
		if (!validSignature) {
			throw new BadRequestException("Invalid Razorpay payment signature.");
		}

		if (STATUS_PAID.equalsIgnoreCase(payment.getStatus())) {
			if (req.getRazorpayPaymentId().trim().equals(payment.getRazorpayPaymentId())) {
				if (payment.getRazorpaySignature() == null || payment.getRazorpaySignature().isBlank()) {
					payment.setRazorpaySignature(req.getRazorpaySignature().trim());
					return paymentRepository.save(payment);
				}
				return payment;
			}
			throw new PaymentConflictException("Payment #" + payment.getId() + " is already marked PAID.");
		}

		BookingDto booking = fetchBookingQuietly(payment.getBookingid());
		if (booking != null && STATUS_CANCELLED.equalsIgnoreCase(booking.getStatus())) {
			throw new PaymentConflictException("Booking #" + payment.getBookingid() + " was cancelled before verification.");
		}

		return finalizeCapturedPayment(payment, booking, req.getRazorpayPaymentId(), req.getRazorpaySignature(), false);
	}

	@Transactional(noRollbackFor = PaymentGatewayException.class)
	public Payment refundPayment(int paymentId, AuthenticatedUser authUser) {
		Payment payment = findByIdAuthorized(paymentId, authUser);

		if (!authUser.isAdmin()) {
			BookingDto booking = fetchBookingQuietly(payment.getBookingid());
			if (booking == null || !STATUS_CANCELLED.equalsIgnoreCase(booking.getStatus())) {
				throw new ForbiddenOperationException(
						"Customers can only request a refund after cancelling the booking.");
			}
		}

		if (STATUS_REFUNDED.equalsIgnoreCase(payment.getStatus())) {
			throw new PaymentConflictException("Payment #" + paymentId + " is already refunded.");
		}
		if (STATUS_REFUND_PENDING.equalsIgnoreCase(payment.getStatus())) {
			throw new PaymentConflictException("Refund is already in progress for payment #" + paymentId + ".");
		}
		if (!STATUS_PAID.equalsIgnoreCase(payment.getStatus())) {
			throw new PaymentConflictException("Only PAID payments can be refunded.");
		}
		if (payment.getRazorpayPaymentId() == null || payment.getRazorpayPaymentId().isBlank()) {
			throw new BadRequestException("Payment #" + paymentId + " has no verified Razorpay payment ID.");
		}

		return executeGatewayRefund(payment);
	}

	@Transactional
	public Payment syncRefundStatus(int paymentId, AuthenticatedUser authUser) {
		Payment payment = findByIdAuthorized(paymentId, authUser);
		if (payment.getRazorpayRefundId() == null || payment.getRazorpayRefundId().isBlank()) {
			throw new BadRequestException("Payment #" + paymentId + " does not have a Razorpay refund ID to check.");
		}
		RazorpayRefundResult refund = razorpayGateway.fetchRefundStatus(payment.getRazorpayRefundId());
		applyRefundResult(payment, refund);
		return paymentRepository.save(payment);
	}

	@Override
	@Transactional
	public void handlePaidBookingCancellation(Payment payment) {
		initiateGatewayRefundForCancelledBooking(payment);
	}

	@Transactional
	public void initiateGatewayRefundForCancelledBooking(Payment payment) {
		if (!STATUS_PAID.equalsIgnoreCase(payment.getStatus())) {
			return;
		}
		if (payment.getRazorpayPaymentId() == null || payment.getRazorpayPaymentId().isBlank()) {
			log.warn("Skipping automatic refund for paymentId={} bookingId={}: missing razorpayPaymentId",
					payment.getId(), payment.getBookingid());
			return;
		}
		try {
			executeGatewayRefund(payment);
		} catch (Exception ex) {
			log.error("Gateway refund failed for cancelled bookingId={} paymentId={}: {}",
					payment.getBookingid(), payment.getId(), ex.getMessage());
		}
	}

	@Transactional
	public void processWebhook(String rawBody, String signatureHeader) {
		if (!razorpayGateway.verifyWebhookSignature(rawBody, signatureHeader)) {
			throw new BadRequestException("Invalid Razorpay webhook signature.");
		}
		JsonNode root;
		try {
			root = objectMapper.readTree(rawBody);
		} catch (JacksonException ex) {
			throw new BadRequestException("Malformed Razorpay webhook payload.");
		}

		String event = root.hasNonNull("event") ? root.get("event").asString() : "";
		if ("payment.captured".equalsIgnoreCase(event)) {
			handlePaymentCapturedWebhook(root);
			return;
		}
		handleRefundWebhook(event, root);
	}

	private void handlePaymentCapturedWebhook(JsonNode root) {
		JsonNode paymentEntity = root.path("payload").path("payment").path("entity");
		if (paymentEntity.isMissingNode() || paymentEntity.isNull()) {
			log.warn("Ignoring payment.captured webhook: missing payload.payment.entity");
			return;
		}

		String razorpayPaymentId = textOrNull(paymentEntity, "id");
		String orderId = textOrNull(paymentEntity, "order_id");
		String currency = textOrNull(paymentEntity, "currency");
		String gatewayStatus = textOrNull(paymentEntity, "status");
		JsonNode amountNode = paymentEntity.get("amount");

		if (orderId == null || orderId.isBlank() || razorpayPaymentId == null || razorpayPaymentId.isBlank()) {
			log.warn("Ignoring payment.captured webhook: missing order_id or payment id");
			return;
		}
		if (gatewayStatus != null && !gatewayStatus.isBlank() && !"captured".equalsIgnoreCase(gatewayStatus.trim())) {
			log.warn("Ignoring payment.captured webhook for orderId={} paymentId={}: unexpected status={}",
					orderId, razorpayPaymentId, gatewayStatus);
			return;
		}

		Payment payment = paymentRepository.findFirstByRazorpayOrderIdOrderByIdAsc(orderId.trim()).orElse(null);
		if (payment == null) {
			log.warn("Ignoring payment.captured webhook for unknown razorpayOrderId={}", orderId);
			return;
		}

		String expectedCurrency = payment.getCurrency();
		if (currency == null || currency.isBlank() || !expectedCurrency.equalsIgnoreCase(currency.trim())) {
			log.warn("Ignoring payment.captured webhook for orderId={} paymentId={}: currency mismatch (expected={}, got={})",
					orderId, payment.getId(), expectedCurrency, currency);
			return;
		}

		if (payment.getAmount() == null || amountNode == null || !amountNode.canConvertToLong()) {
			log.warn("Ignoring payment.captured webhook for orderId={} paymentId={}: invalid amount node={}",
					orderId, payment.getId(), amountNode);
			return;
		}
		long expectedPaise = razorpayGateway.toPaise(payment.getAmount());
		long receivedPaise = amountNode.asLong();
		if (receivedPaise != expectedPaise) {
			log.warn("Ignoring payment.captured webhook for orderId={} paymentId={}: amount mismatch (expected={} paise, got={} paise)",
					orderId, payment.getId(), expectedPaise, receivedPaise);
			return;
		}

		String currentStatus = payment.getStatus();
		if (STATUS_REFUNDED.equalsIgnoreCase(currentStatus)
				|| STATUS_REFUND_PENDING.equalsIgnoreCase(currentStatus)) {
			log.info("Ignoring duplicate payment.captured webhook for paymentId={} already in status={}",
					payment.getId(), currentStatus);
			return;
		}
		if (STATUS_PAID.equalsIgnoreCase(currentStatus)) {
			if (payment.getRazorpayPaymentId() == null || payment.getRazorpayPaymentId().isBlank()) {
				payment.setRazorpayPaymentId(razorpayPaymentId.trim());
				paymentRepository.save(payment);
			} else if (!payment.getRazorpayPaymentId().trim().equals(razorpayPaymentId.trim())) {
				log.warn("Ignoring payment.captured webhook for orderId={} paymentId={}: already PAID with razorpayPaymentId={}, ignoring {}",
						orderId, payment.getId(), payment.getRazorpayPaymentId(), razorpayPaymentId);
			}
			return;
		}

		BookingDto booking = fetchBookingForWebhook(payment);
		boolean bookingCancelled = STATUS_CANCELLED.equalsIgnoreCase(currentStatus)
				|| (booking != null && STATUS_CANCELLED.equalsIgnoreCase(booking.getStatus()));
		if (bookingCancelled) {
			log.warn("Captured Razorpay paymentId={} for cancelled bookingId={} paymentId={} orderId={}; marking PAID so refund can be initiated",
					razorpayPaymentId.trim(), payment.getBookingid(), payment.getId(), orderId.trim());
		}

		finalizeCapturedPayment(payment, booking, razorpayPaymentId, null, bookingCancelled);
	}

	private void handleRefundWebhook(String event, JsonNode root) {
		JsonNode refundEntity = root.path("payload").path("refund").path("entity");
		if (refundEntity.isMissingNode() || refundEntity.isNull()) {
			return;
		}

		String refundId = textOrNull(refundEntity, "id");
		String paymentIdStr = textOrNull(refundEntity, "payment_id");
		String refundState = textOrNull(refundEntity, "status");

		Payment target = null;
		if (refundId != null && !refundId.isBlank()) {
			target = paymentRepository.findFirstByRazorpayRefundId(refundId).orElse(null);
		}
		if (target == null && paymentIdStr != null && !paymentIdStr.isBlank()) {
			target = paymentRepository.findFirstByRazorpayPaymentId(paymentIdStr).orElse(null);
		}
		if (target == null) {
			log.warn("Ignoring Razorpay webhook event={} for unknown payment/refund ({}, {})",
					event, paymentIdStr, refundId);
			return;
		}

		if ("refund.processed".equalsIgnoreCase(event) || "processed".equalsIgnoreCase(refundState)) {
			if (refundId != null) {
				target.setRazorpayRefundId(refundId);
			}
			target.setRefundStatus("processed");
			target.setStatus(STATUS_REFUNDED);
			target.setPaymentDate(LocalDate.now());
			paymentRepository.save(target);
		} else if ("refund.failed".equalsIgnoreCase(event) || "failed".equalsIgnoreCase(refundState)) {
			if (refundId != null) {
				target.setRazorpayRefundId(refundId);
			}
			target.setRefundStatus("failed");
			target.setStatus(STATUS_PAID);
			paymentRepository.save(target);
		} else if ("refund.created".equalsIgnoreCase(event) || "pending".equalsIgnoreCase(refundState)) {
			if (refundId != null) {
				target.setRazorpayRefundId(refundId);
			}
			target.setRefundStatus("pending");
			if (STATUS_PAID.equalsIgnoreCase(target.getStatus())) {
				target.setStatus(STATUS_REFUND_PENDING);
			}
			paymentRepository.save(target);
		}
	}

	private Payment finalizeCapturedPayment(
			Payment payment,
			BookingDto booking,
			String razorpayPaymentId,
			String checkoutSignature,
			boolean bookingCancelled) {
		if (!bookingCancelled && booking != null && booking.getTotalAmount() != null
				&& booking.getTotalAmount().compareTo(BigDecimal.ZERO) > 0) {
			payment.setAmount(booking.getTotalAmount().setScale(2, RoundingMode.HALF_UP));
		}
		payment.setRazorpayPaymentId(razorpayPaymentId.trim());
		if (checkoutSignature != null && !checkoutSignature.isBlank()) {
			payment.setRazorpaySignature(checkoutSignature.trim());
		}
		payment.setCurrency(CURRENCY_INR);
		payment.setStatus(STATUS_PAID);
		payment.setPaymentDate(LocalDate.now());
		return paymentRepository.save(payment);
	}

	private String textOrNull(JsonNode node, String field) {
		return node != null && node.hasNonNull(field) ? node.get(field).asString() : null;
	}

	@Transactional
	public void deleteAdmin(int id) {
		Payment payment = paymentRepository.findById(id)
				.orElseThrow(() -> new ResourceNotFoundException("Payment #" + id + " not found."));

		String st = payment.getStatus() != null ? payment.getStatus().toUpperCase() : "";
		if (STATUS_PAID.equals(st) || STATUS_REFUND_PENDING.equals(st) || STATUS_REFUNDED.equals(st)) {
			throw new PaymentConflictException(
					"Cannot delete payment #" + id + " because it is in status " + st + ".");
		}

		try {
			BookingDto booking = bookingClient.findById(payment.getBookingid());
			if (booking != null && !STATUS_CANCELLED.equalsIgnoreCase(booking.getStatus())) {
				throw new PaymentConflictException(
						"Cannot delete payment #" + id + " while booking #" + payment.getBookingid() + " is active. Cancel the booking instead.");
			}
		} catch (FeignException.NotFound ex) {
			// Referenced booking no longer exists; safe to remove orphan PENDING/CANCELLED record.
		} catch (FeignException.Forbidden | FeignException.Unauthorized ex) {
			throw new ForbiddenOperationException("You do not have permission to verify the linked booking.");
		} catch (FeignException | DownstreamServiceUnavailableException ex) {
			throw new PaymentConflictException("Unable to verify linked booking status; payment deletion blocked.");
		}

		paymentRepository.deleteById(id);
	}

	private Payment executeGatewayRefund(Payment payment) {
		String idempotencyKey = "rfnd_pay_" + payment.getId() + "_bk_" + payment.getBookingid();
		RazorpayRefundResult refund = razorpayGateway.createRefund(
				payment.getRazorpayPaymentId(),
				payment.getAmount(),
				"refund_pay_" + payment.getId(),
				idempotencyKey);

		applyRefundResult(payment, refund);
		Payment saved = paymentRepository.save(payment);
		if ("failed".equalsIgnoreCase(refund.status())) {
			throw new PaymentGatewayException("Razorpay refund was declined by gateway.");
		}
		return saved;
	}

	private void applyRefundResult(Payment payment, RazorpayRefundResult refund) {
		payment.setRazorpayRefundId(refund.id());
		payment.setRefundStatus(refund.status());
		if ("processed".equalsIgnoreCase(refund.status())) {
			payment.setStatus(STATUS_REFUNDED);
			payment.setPaymentDate(LocalDate.now());
		} else if ("pending".equalsIgnoreCase(refund.status())) {
			payment.setStatus(STATUS_REFUND_PENDING);
		} else {
			payment.setStatus(STATUS_PAID);
		}
	}

	private BookingDto fetchAndAuthorizeBooking(int bookingId, AuthenticatedUser authUser) {
		BookingDto booking;
		try {
			booking = bookingClient.findById(bookingId);
		} catch (FeignException.NotFound ex) {
			throw new ResourceNotFoundException("Booking #" + bookingId + " not found.");
		} catch (FeignException.Forbidden ex) {
			throw new ForbiddenOperationException("You do not have permission to access booking #" + bookingId + ".");
		}
		if (booking == null) {
			throw new ResourceNotFoundException("Booking #" + bookingId + " not found.");
		}
		if (!authUser.isAdmin() && booking.getCustomerid() != authUser.getCustomerId()) {
			throw new ForbiddenOperationException("You do not have permission to pay for booking #" + bookingId + ".");
		}
		return booking;
	}

	private BookingDto fetchBookingQuietly(int bookingId) {
		try {
			return bookingClient.findById(bookingId);
		} catch (FeignException | DownstreamServiceUnavailableException ex) {
			return null;
		}
	}

	private BookingDto fetchBookingForWebhook(Payment payment) {
		int bookingId = payment.getBookingid();
		int customerId = payment.getCustomerid();
		try (WebhookFeignAuthScope.Scope ignored = WebhookFeignAuthScope.open(bookingId, customerId)) {
			return bookingClient.findById(bookingId);
		} catch (FeignException.NotFound ex) {
			log.warn("Booking #{} not found while processing Razorpay webhook; recording captured payment as refundable", bookingId);
			return null;
		} catch (DownstreamServiceUnavailableException ex) {
			throw ex;
		} catch (FeignException ex) {
			throw new DownstreamServiceUnavailableException(
					"Booking service unavailable while processing Razorpay webhook.");
		}
	}

	private void verifyCustomerExists(int customerId) {
		try {
			if (customerClient.findById(customerId) == null) {
				throw new ResourceNotFoundException("Customer #" + customerId + " not found.");
			}
		} catch (FeignException.NotFound ex) {
			throw new ResourceNotFoundException("Customer #" + customerId + " not found.");
		} catch (FeignException.Forbidden ex) {
			throw new ForbiddenOperationException("Forbidden to access customer #" + customerId + ".");
		}
	}

	private void validatePayableBooking(BookingDto booking) {
		if (STATUS_CANCELLED.equalsIgnoreCase(booking.getStatus())) {
			throw new PaymentConflictException("Cancelled bookings cannot be paid.");
		}
	}

	private BigDecimal requirePositiveAmount(BigDecimal amount, int bookingId) {
		if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
			throw new BadRequestException("Booking #" + bookingId + " has no valid server-calculated amount.");
		}
		return amount.setScale(2, RoundingMode.HALF_UP);
	}

	private void enforceOwnerOrAdmin(Payment payment, AuthenticatedUser authUser) {
		if (!authUser.isAdmin() && payment.getCustomerid() != authUser.getCustomerId()) {
			throw new ForbiddenOperationException("You do not have permission to access this payment.");
		}
	}
}