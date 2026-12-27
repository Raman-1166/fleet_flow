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

import com.example.demo.dto.FeedbackRequest;
import com.example.demo.dto.FeedbackResponse;
import com.example.demo.security.AuthenticatedUser;
import com.example.demo.service.FeedbackService;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/feedbacks")
public class FeedbackController {

	private final FeedbackService feedbackService;

	public FeedbackController(FeedbackService feedbackService) {
		this.feedbackService = feedbackService;
	}

	@PostMapping
	public ResponseEntity<FeedbackResponse> save(
			@RequestParam("bookingid") int bookingid,
			@RequestParam(value = "customerid", required = false) Integer customeridParam,
			@RequestParam("tripid") int tripid,
			@Valid @RequestBody FeedbackRequest request,
			@AuthenticationPrincipal AuthenticatedUser authUser) {
		return ResponseEntity.status(HttpStatus.CREATED)
				.body(feedbackService.create(bookingid, customeridParam, tripid, request, authUser));
	}

	@GetMapping("/{id:\\d+}")
	public ResponseEntity<FeedbackResponse> findById(
			@PathVariable("id") int id,
			@AuthenticationPrincipal AuthenticatedUser authUser) {
		return ResponseEntity.ok(feedbackService.findByIdAuthorized(id, authUser));
	}

	@GetMapping
	public List<FeedbackResponse> findAll(@AuthenticationPrincipal AuthenticatedUser authUser) {
		return feedbackService.findAllAuthorized(authUser);
	}

	@GetMapping("/exists")
	@PreAuthorize("hasRole('ADMIN')")
	public boolean existsByReference(
			@RequestParam(value = "bookingid", required = false) Integer bookingid,
			@RequestParam(value = "customerid", required = false) Integer customerid,
			@RequestParam(value = "tripid", required = false) Integer tripid) {
		return feedbackService.existsByReference(bookingid, customerid, tripid);
	}

	@PutMapping("/{id:\\d+}")
	public ResponseEntity<FeedbackResponse> update(
			@PathVariable("id") int id,
			@Valid @RequestBody FeedbackRequest request,
			@AuthenticationPrincipal AuthenticatedUser authUser) {
		return ResponseEntity.ok(feedbackService.update(id, request, authUser));
	}

	@DeleteMapping("/{id:\\d+}")
	@PreAuthorize("hasRole('ADMIN')")
	public ResponseEntity<Void> delete(@PathVariable("id") int id) {
		feedbackService.deleteAdmin(id);
		return ResponseEntity.ok().build();
	}
}
