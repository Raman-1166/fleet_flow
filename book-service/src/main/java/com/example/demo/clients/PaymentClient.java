package com.example.demo.clients;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

@FeignClient(name = "paymentservice", fallbackFactory = PaymentClientFallbackFactory.class)
public interface PaymentClient {

	@GetMapping("/payments/exists")
	boolean existsByBookingid(@RequestParam("bookingid") int bookingid);
}