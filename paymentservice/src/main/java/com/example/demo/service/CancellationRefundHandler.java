package com.example.demo.service;

import com.example.demo.model.Payment;

@FunctionalInterface
public interface CancellationRefundHandler {
	void handlePaidBookingCancellation(Payment payment);
}