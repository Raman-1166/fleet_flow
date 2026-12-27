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
import org.springframework.web.bind.annotation.RestController;

import com.example.demo.dto.VehicleRequest;
import com.example.demo.dto.VehicleResponse;
import com.example.demo.service.VehicleService;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/vehicles")
public class VehicleController {

	private final VehicleService vehicleService;

	public VehicleController(VehicleService vehicleService) {
		this.vehicleService = vehicleService;
	}

	@PostMapping
	@PreAuthorize("hasRole('ADMIN')")
	public ResponseEntity<VehicleResponse> save(@Valid @RequestBody VehicleRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED).body(vehicleService.create(request));
	}

	@GetMapping
	public List<VehicleResponse> findAll() {
		return vehicleService.findAll();
	}

	@GetMapping("/{id:\\d+}")
	public ResponseEntity<VehicleResponse> findById(@PathVariable("id") int id) {
		return ResponseEntity.ok(vehicleService.findById(id));
	}

	@PutMapping("/{id:\\d+}")
	@PreAuthorize("hasRole('ADMIN')")
	public ResponseEntity<VehicleResponse> update(
			@PathVariable("id") int id,
			@Valid @RequestBody VehicleRequest request) {
		return ResponseEntity.ok(vehicleService.update(id, request));
	}

	@DeleteMapping("/{id:\\d+}")
	@PreAuthorize("hasRole('ADMIN')")
	public ResponseEntity<Integer> delete(@PathVariable("id") int id) {
		vehicleService.delete(id);
		return ResponseEntity.ok(1);
	}
}
