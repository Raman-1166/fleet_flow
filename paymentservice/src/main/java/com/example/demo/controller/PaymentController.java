package com.example.demo.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.demo.dto.CreatePaymentOrderRequest;
import com.example.demo.dto.PaymentResponse;
import com.example.demo.dto.RazorpayOrderResponseDto;
import com.example.demo.dto.VerifyPaymentRequest;
import com.example.demo.exception.BadRequestException;
import com.example.demo.security.AuthenticatedUser;
import com.example.demo.service.PaymentService;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/payments")
public class PaymentController {

	private final PaymentService paymentService;

	public PaymentController(PaymentService paymentService) {
		this.paymentService = paymentService;
	}

	@PostMapping
	public ResponseEntity<PaymentResponse> createPendingPayment(
			@RequestParam("bookingid") int bookingid,
			@RequestBody(required = false) String ignoredBody,
			@AuthenticationPrincipal AuthenticatedUser authUser) {
		return ResponseEntity.status(HttpStatus.CREATED)
				.body(PaymentResponse.from(paymentService.ensurePendingPaymentForBooking(bookingid, authUser)));
	}

	@PostMapping("/orders")
	public ResponseEntity<RazorpayOrderResponseDto> createOrder(
			@RequestParam(value = "bookingid", required = false) Integer bookingidParam,
			@RequestBody(required = false) CreatePaymentOrderRequest request,
			@AuthenticationPrincipal AuthenticatedUser authUser) {
		Integer bookingId = bookingidParam != null
				? bookingidParam
				: (request != null ? request.getBookingId() : null);
		if (bookingId == null || bookingId <= 0) {
			throw new BadRequestException("bookingid is required and must be positive.");
		}
		RazorpayOrderResponseDto order = paymentService.createRazorpayOrder(bookingId, authUser);
		return ResponseEntity.status(HttpStatus.CREATED).body(order);
	}

	@PostMapping("/verify")
	public ResponseEntity<PaymentResponse> verifyPayment(
			@Valid @RequestBody VerifyPaymentRequest request,
			@AuthenticationPrincipal AuthenticatedUser authUser) {
		return ResponseEntity.ok(PaymentResponse.from(paymentService.verifyRazorpayPayment(request, authUser)));
	}

	@PostMapping("/{id:\\d+}/refund")
	public ResponseEntity<PaymentResponse> refundPayment(
			@PathVariable("id") int id,
			@AuthenticationPrincipal AuthenticatedUser authUser) {
		return ResponseEntity.ok(PaymentResponse.from(paymentService.refundPayment(id, authUser)));
	}

	@PostMapping("/{id:\\d+}/refund/sync")
	public ResponseEntity<PaymentResponse> syncRefundStatus(
			@PathVariable("id") int id,
			@AuthenticationPrincipal AuthenticatedUser authUser) {
		return ResponseEntity.ok(PaymentResponse.from(paymentService.syncRefundStatus(id, authUser)));
	}

	@PostMapping("/webhook")
	public ResponseEntity<Void> webhook(
			@RequestBody String rawBody,
			@RequestHeader(value = "X-Razorpay-Signature", required = false) String signature) {
		paymentService.processWebhook(rawBody, signature);
		return ResponseEntity.ok().build();
	}

	@GetMapping("/{id:\\d+}")
	public ResponseEntity<PaymentResponse> findById(
			@PathVariable("id") int id,
			@AuthenticationPrincipal AuthenticatedUser authUser) {
		return ResponseEntity.ok(paymentService.findResponseByIdAuthorized(id, authUser));
	}

	@GetMapping
	public List<PaymentResponse> findAll(@AuthenticationPrincipal AuthenticatedUser authUser) {
		return paymentService.findAllAuthorized(authUser);
	}

	@GetMapping("/exists")
	@PreAuthorize("hasRole('ADMIN')")
	public boolean existsByReference(
			@RequestParam(value = "bookingid", required = false) Integer bookingid,
			@RequestParam(value = "customerid", required = false) Integer customerid) {
		return paymentService.existsByBookingOrCustomer(bookingid, customerid);
	}

	@PutMapping("/{id:\\d+}")
	public ResponseEntity<PaymentResponse> updateDisabled(
			@PathVariable("id") int id,
			@AuthenticationPrincipal AuthenticatedUser authUser) {
		paymentService.findByIdAuthorized(id, authUser);
		throw new BadRequestException(
				"Direct payment amount or status updates are disabled. Use Razorpay order verification or refund endpoints.");
	}

	@DeleteMapping("/{id:\\d+}")
	@PreAuthorize("hasRole('ADMIN')")
	public ResponseEntity<Void> delete(@PathVariable("id") int id) {
		paymentService.deleteAdmin(id);
		return ResponseEntity.ok().build();
	}
}
