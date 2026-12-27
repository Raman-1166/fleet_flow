package com.example.demo.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.example.demo.model.Payment;

public class PaymentResponse {

	private int id;
	private int customerid;
	private int bookingid;
	private BigDecimal amount;
	private String currency;
	private LocalDate paymentDate;
	private String status;
	private String razorpayOrderId;
	private String razorpayPaymentId;
	private String razorpayRefundId;
	private String refundStatus;

	public PaymentResponse() {
	}

	public static PaymentResponse from(Payment payment) {
		PaymentResponse dto = new PaymentResponse();
		dto.setId(payment.getId());
		dto.setCustomerid(payment.getCustomerid());
		dto.setBookingid(payment.getBookingid());
		dto.setAmount(payment.getAmount());
		dto.setCurrency(payment.getCurrency());
		dto.setPaymentDate(payment.getPaymentDate());
		dto.setStatus(payment.getStatus());
		dto.setRazorpayOrderId(payment.getRazorpayOrderId());
		dto.setRazorpayPaymentId(payment.getRazorpayPaymentId());
		dto.setRazorpayRefundId(payment.getRazorpayRefundId());
		dto.setRefundStatus(payment.getRefundStatus());
		return dto;
	}

	public int getId() {
		return id;
	}

	public void setId(int id) {
		this.id = id;
	}

	public int getCustomerid() {
		return customerid;
	}

	public void setCustomerid(int customerid) {
		this.customerid = customerid;
	}

	public int getBookingid() {
		return bookingid;
	}

	public void setBookingid(int bookingid) {
		this.bookingid = bookingid;
	}

	public BigDecimal getAmount() {
		return amount;
	}

	public void setAmount(BigDecimal amount) {
		this.amount = amount;
	}

	public String getCurrency() {
		return currency;
	}

	public void setCurrency(String currency) {
		this.currency = currency;
	}

	public LocalDate getPaymentDate() {
		return paymentDate;
	}

	public void setPaymentDate(LocalDate paymentDate) {
		this.paymentDate = paymentDate;
	}

	public String getStatus() {
		return status;
	}

	public void setStatus(String status) {
		this.status = status;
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

	public String getRazorpayRefundId() {
		return razorpayRefundId;
	}

	public void setRazorpayRefundId(String razorpayRefundId) {
		this.razorpayRefundId = razorpayRefundId;
	}

	public String getRefundStatus() {
		return refundStatus;
	}

	public void setRefundStatus(String refundStatus) {
		this.refundStatus = refundStatus;
	}
}