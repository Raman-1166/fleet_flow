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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.demo.dto.BookingResponse;
import com.example.demo.dto.CreateBookingRequest;
import com.example.demo.dto.UpdateBookingRequest;
import com.example.demo.security.AuthenticatedUser;
import com.example.demo.service.BookingService;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/books")
public class BookController {

	private final BookingService bookingService;

	public BookController(BookingService bookingService) {
		this.bookingService = bookingService;
	}

	@PostMapping
	public ResponseEntity<BookingResponse> save(
			@RequestParam(value = "customerid", required = false) Integer customeridParam,
			@RequestParam(value = "vehicleid", required = false) Integer vehicleidParam,
			@Valid @RequestBody CreateBookingRequest request,
			@AuthenticationPrincipal AuthenticatedUser authUser) {
		BookingResponse created = BookingResponse.from(
				bookingService.createBooking(vehicleidParam, customeridParam, request, authUser));
		return ResponseEntity.status(HttpStatus.CREATED).body(created);
	}

	@GetMapping
	public List<BookingResponse> findAll(@AuthenticationPrincipal AuthenticatedUser authUser) {
		return bookingService.findBookingResponses(authUser);
	}

	@GetMapping("/{id:\\d+}")
	public ResponseEntity<BookingResponse> findById(
			@PathVariable("id") int id,
			@AuthenticationPrincipal AuthenticatedUser authUser) {
		return ResponseEntity.ok(bookingService.findResponseByIdAuthorized(id, authUser));
	}

	@GetMapping("/exists")
	@PreAuthorize("hasRole('ADMIN')")
	public boolean existsByReference(
			@RequestParam(value = "vehicleid", required = false) Integer vehicleid,
			@RequestParam(value = "customerid", required = false) Integer customerid) {
		return bookingService.existsByVehicleOrCustomer(vehicleid, customerid);
	}

	@PutMapping("/{id:\\d+}")
	public ResponseEntity<BookingResponse> update(
			@PathVariable("id") int id,
			@Valid @RequestBody UpdateBookingRequest request,
			@AuthenticationPrincipal AuthenticatedUser authUser) {
		return ResponseEntity.ok(BookingResponse.from(bookingService.updateBooking(id, request, authUser)));
	}

	@PostMapping("/{id:\\d+}/cancel")
	public ResponseEntity<BookingResponse> cancel(
			@PathVariable("id") int id,
			@AuthenticationPrincipal AuthenticatedUser authUser) {
		return ResponseEntity.ok(BookingResponse.from(bookingService.cancelBooking(id, authUser)));
	}

	@DeleteMapping("/{id:\\d+}")
	@PreAuthorize("hasRole('ADMIN')")
	public ResponseEntity<Integer> delete(@PathVariable("id") int id) {
		bookingService.deleteBookingAdmin(id);
		return ResponseEntity.ok(1);
	}
}
