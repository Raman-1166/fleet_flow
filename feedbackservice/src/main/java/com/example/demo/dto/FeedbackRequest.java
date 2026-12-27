package com.example.demo.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public class FeedbackRequest {

	@Min(value = 1, message = "ratingscore must be at least 1")
	@Max(value = 5, message = "ratingscore must be at most 5")
	private int ratingscore;

	@NotBlank(message = "Comments are required")
	@Size(max = 1000, message = "Comments must not exceed 1000 characters")
	private String comments;

	public int getRatingscore() {
		return ratingscore;
	}

	public void setRatingscore(int ratingscore) {
		this.ratingscore = ratingscore;
	}

	public String getComments() {
		return comments;
	}

	public void setComments(String comments) {
		this.comments = comments;
	}
}