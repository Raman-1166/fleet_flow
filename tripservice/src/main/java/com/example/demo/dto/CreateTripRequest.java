package com.example.demo.dto;

import java.time.LocalDate;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public class CreateTripRequest {

	@NotBlank(message = "Trip title is required")
	@Size(max = 120, message = "Title must not exceed 120 characters")
	private String title;

	@NotBlank(message = "Route details are required")
	@Size(max = 500, message = "Route details must not exceed 500 characters")
	private String routeDetails;

	@NotNull(message = "duedate is required")
	private LocalDate duedate;

	public String getTitle() {
		return title;
	}

	public void setTitle(String title) {
		this.title = title;
	}

	public String getRouteDetails() {
		return routeDetails;
	}

	public void setRouteDetails(String routeDetails) {
		this.routeDetails = routeDetails;
	}

	public LocalDate getDuedate() {
		return duedate;
	}

	public void setDuedate(LocalDate duedate) {
		this.duedate = duedate;
	}
}