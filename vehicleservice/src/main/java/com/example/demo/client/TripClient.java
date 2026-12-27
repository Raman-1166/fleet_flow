package com.example.demo.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

@FeignClient(name = "tripservice", fallbackFactory = TripClientFallbackFactory.class)
public interface TripClient {

	@GetMapping("/trips/exists")
	boolean existsByVehicleid(@RequestParam("vehicleid") int vehicleid);
}