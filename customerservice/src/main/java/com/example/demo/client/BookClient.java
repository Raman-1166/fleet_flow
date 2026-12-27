package com.example.demo.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

@FeignClient(name = "book-service", fallbackFactory = BookClientFallbackFactory.class)
public interface BookClient {

	@GetMapping("/books/exists")
	boolean existsByCustomerid(@RequestParam("customerid") int customerid);
}