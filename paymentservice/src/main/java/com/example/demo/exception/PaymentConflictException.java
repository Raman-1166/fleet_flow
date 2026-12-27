package com.example.demo.exception;

public class PaymentConflictException extends RuntimeException {
	public PaymentConflictException(String message) {
		super(message);
	}
}