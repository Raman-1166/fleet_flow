package com.example.demo.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

@FeignClient(name = "feedbackservice", fallbackFactory = FeedbackClientFallbackFactory.class)
public interface FeedbackClient {

	@GetMapping("/feedbacks/exists")
	boolean existsByCustomerid(@RequestParam("customerid") int customerid);
}