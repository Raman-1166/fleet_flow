package com.example.demo.dto;

import java.time.LocalDate;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public class UpdateBookingRequest {

	private LocalDate startDate;

	@NotNull(message = "durationDays is required")
	@Min(value = 1, message = "durationDays must be at least 1")
	@Max(value = 365, message = "durationDays must not exceed 365")
	private Integer durationDays;

	public LocalDate getStartDate() {
		return startDate;
	}

	public void setStartDate(LocalDate startDate) {
		this.startDate = startDate;
	}

	public Integer getDurationDays() {
		return durationDays;
	}

	public void setDurationDays(Integer durationDays) {
		this.durationDays = durationDays;
	}
}