package com.example.demo.dto;

import java.math.BigDecimal;

public class RazorpayOrderResponseDto {

	private int paymentId;
	private int bookingId;
	private String orderId;
	private String keyId;
	private BigDecimal amount;
	private long amountInPaise;
	private String currency;
	private String status;

	public RazorpayOrderResponseDto() {
	}

	public RazorpayOrderResponseDto(
			int paymentId,
			int bookingId,
			String orderId,
			String keyId,
			BigDecimal amount,
			long amountInPaise,
			String currency,
			String status) {
		this.paymentId = paymentId;
		this.bookingId = bookingId;
		this.orderId = orderId;
		this.keyId = keyId;
		this.amount = amount;
		this.amountInPaise = amountInPaise;
		this.currency = currency;
		this.status = status;
	}

	public int getPaymentId() {
		return paymentId;
	}

	public void setPaymentId(int paymentId) {
		this.paymentId = paymentId;
	}

	public int getBookingId() {
		return bookingId;
	}

	public void setBookingId(int bookingId) {
		this.bookingId = bookingId;
	}

	public String getOrderId() {
		return orderId;
	}

	public void setOrderId(String orderId) {
		this.orderId = orderId;
	}

	public String getKeyId() {
		return keyId;
	}

	public void setKeyId(String keyId) {
		this.keyId = keyId;
	}

	public BigDecimal getAmount() {
		return amount;
	}

	public void setAmount(BigDecimal amount) {
		this.amount = amount;
	}

	public long getAmountInPaise() {
		return amountInPaise;
	}

	public void setAmountInPaise(long amountInPaise) {
		this.amountInPaise = amountInPaise;
	}

	public String getCurrency() {
		return currency;
	}

	public void setCurrency(String currency) {
		this.currency = currency;
	}

	public String getStatus() {
		return status;
	}

	public void setStatus(String status) {
		this.status = status;
	}
}