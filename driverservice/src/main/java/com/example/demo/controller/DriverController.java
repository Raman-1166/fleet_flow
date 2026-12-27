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

import com.example.demo.dto.DriverRequest;
import com.example.demo.dto.DriverResponse;
import com.example.demo.service.DriverService;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/drivers")
public class DriverController {

	private final DriverService driverService;

	public DriverController(DriverService driverService) {
		this.driverService = driverService;
	}

	@PostMapping
	@PreAuthorize("hasRole('ADMIN')")
	public ResponseEntity<DriverResponse> save(@Valid @RequestBody DriverRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED).body(driverService.create(request));
	}

	@GetMapping
	public List<DriverResponse> findAll() {
		return driverService.findAll();
	}

	@GetMapping("/{id:\\d+}")
	public ResponseEntity<DriverResponse> findById(@PathVariable("id") int id) {
		return ResponseEntity.ok(driverService.findById(id));
	}

	@PutMapping("/{id:\\d+}")
	@PreAuthorize("hasRole('ADMIN')")
	public ResponseEntity<DriverResponse> update(
			@PathVariable("id") int id,
			@Valid @RequestBody DriverRequest request) {
		return ResponseEntity.ok(driverService.update(id, request));
	}

	@DeleteMapping("/{id:\\d+}")
	@PreAuthorize("hasRole('ADMIN')")
	public ResponseEntity<Integer> delete(@PathVariable("id") int id) {
		driverService.delete(id);
		return ResponseEntity.ok(1);
	}
}
