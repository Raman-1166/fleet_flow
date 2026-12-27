package com.example.demo.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.demo.dto.CreateTripRequest;
import com.example.demo.dto.TripResponse;
import com.example.demo.dto.UpdateTripRequest;
import com.example.demo.service.TripService;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/trips")
public class TripController {

	private final TripService tripService;

	public TripController(TripService tripService) {
		this.tripService = tripService;
	}

	@PostMapping
	@PreAuthorize("hasRole('ADMIN')")
	public ResponseEntity<TripResponse> save(
			@RequestParam("driverid") int driverid,
			@RequestParam("vehicleid") int vehicleid,
			@Valid @RequestBody CreateTripRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED)
				.body(tripService.create(driverid, vehicleid, request));
	}

	@GetMapping("/{id:\\d+}")
	public ResponseEntity<TripResponse> findById(@PathVariable("id") int id) {
		return ResponseEntity.ok(tripService.findById(id));
	}

	@GetMapping
	public List<TripResponse> findAll() {
		return tripService.findAll();
	}

	@GetMapping("/exists")
	@PreAuthorize("hasRole('ADMIN')")
	public boolean existsByReference(
			@RequestParam(value = "vehicleid", required = false) Integer vehicleid,
			@RequestParam(value = "driverid", required = false) Integer driverid) {
		return tripService.existsByVehicleOrDriver(vehicleid, driverid);
	}

	@PutMapping("/{id:\\d+}")
	@PreAuthorize("hasRole('ADMIN')")
	public ResponseEntity<TripResponse> update(
			@PathVariable("id") int id,
			@Valid @RequestBody UpdateTripRequest request) {
		return ResponseEntity.ok(tripService.update(id, request));
	}

	@DeleteMapping("/{id:\\d+}")
	@PreAuthorize("hasRole('ADMIN')")
	public ResponseEntity<Void> delete(@PathVariable("id") int id) {
		tripService.delete(id);
		return ResponseEntity.ok().build();
	}
}