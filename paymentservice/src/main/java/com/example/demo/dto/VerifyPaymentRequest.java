package com.example.demo.dto;

import jakarta.validation.constraints.NotBlank;

public class VerifyPaymentRequest {

	private Integer paymentId;
	private Integer bookingId;

	@NotBlank(message = "razorpayOrderId is required")
	private String razorpayOrderId;

	@NotBlank(message = "razorpayPaymentId is required")
	private String razorpayPaymentId;

	@NotBlank(message = "razorpaySignature is required")
	private String razorpaySignature;

	public Integer getPaymentId() {
		return paymentId;
	}

	public void setPaymentId(Integer paymentId) {
		this.paymentId = paymentId;
	}

	public Integer getBookingId() {
		return bookingId;
	}

	public void setBookingId(Integer bookingId) {
		this.bookingId = bookingId;
	}

	public String getRazorpayOrderId() {
		return razorpayOrderId;
	}

	public void setRazorpayOrderId(String razorpayOrderId) {
		this.razorpayOrderId = razorpayOrderId;
	}

	public String getRazorpayPaymentId() {
		return razorpayPaymentId;
	}

	public void setRazorpayPaymentId(String razorpayPaymentId) {
		this.razorpayPaymentId = razorpayPaymentId;
	}

	public String getRazorpaySignature() {
		return razorpaySignature;
	}

	public void setRazorpaySignature(String razorpaySignature) {
		this.razorpaySignature = razorpaySignature;
	}
}