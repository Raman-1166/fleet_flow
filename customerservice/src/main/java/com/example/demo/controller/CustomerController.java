package com.example.demo.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.demo.dto.AdminCreateCustomerRequest;
import com.example.demo.dto.CustomerResponse;
import com.example.demo.dto.UpdateProfileRequest;
import com.example.demo.security.AuthenticatedUser;
import com.example.demo.service.CustomerService;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/customers")
public class CustomerController {

	private final CustomerService customerService;

	public CustomerController(CustomerService customerService) {
		this.customerService = customerService;
	}

	@GetMapping("/me")
	public CustomerResponse getMyProfile(@AuthenticationPrincipal AuthenticatedUser authUser) {
		return customerService.getMyProfile(authUser);
	}

	@PutMapping("/me")
	public ResponseEntity<CustomerResponse> updateMyProfile(
			@AuthenticationPrincipal AuthenticatedUser authUser,
			@Valid @RequestBody UpdateProfileRequest request) {
		return ResponseEntity.ok(customerService.updateMyProfile(authUser, request));
	}

	@PostMapping
	@PreAuthorize("hasRole('ADMIN')")
	public ResponseEntity<CustomerResponse> save(@Valid @RequestBody AdminCreateCustomerRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED).body(customerService.createByAdmin(request));
	}

	@GetMapping
	@PreAuthorize("hasRole('ADMIN')")
	public List<CustomerResponse> findAll() {
		return customerService.findAll();
	}

	@GetMapping("/{id:\\d+}")
	public CustomerResponse findById(
			@PathVariable("id") int id,
			@AuthenticationPrincipal AuthenticatedUser authUser) {
		return customerService.findByIdAuthorized(id, authUser);
	}

	@PutMapping("/{id:\\d+}")
	public ResponseEntity<CustomerResponse> update(
			@PathVariable("id") int id,
			@Valid @RequestBody UpdateProfileRequest request,
			@AuthenticationPrincipal AuthenticatedUser authUser) {
		return ResponseEntity.ok(customerService.updateAuthorized(id, request, authUser));
	}

	@DeleteMapping("/{id:\\d+}")
	@PreAuthorize("hasRole('ADMIN')")
	public int delete(
			@PathVariable("id") int id,
			@AuthenticationPrincipal AuthenticatedUser authUser) {
		customerService.deleteByAdmin(id, authUser);
		return 1;
	}
}
