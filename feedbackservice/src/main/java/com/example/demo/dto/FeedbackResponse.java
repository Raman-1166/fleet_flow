package com.example.demo.dto;

import java.time.LocalDate;

import com.example.demo.model.Feedback;

public class FeedbackResponse {

	private int id;
	private int customerid;
	private int tripid;
	private int bookingid;
	private int ratingscore;
	private String comments;
	private LocalDate feedbackdate;

	public FeedbackResponse() {
	}

	public FeedbackResponse(
			int id,
			int customerid,
			int tripid,
			int bookingid,
			int ratingscore,
			String comments,
			LocalDate feedbackdate) {
		this.id = id;
		this.customerid = customerid;
		this.tripid = tripid;
		this.bookingid = bookingid;
		this.ratingscore = ratingscore;
		this.comments = comments;
		this.feedbackdate = feedbackdate;
	}

	public static FeedbackResponse from(Feedback feedback) {
		return new FeedbackResponse(
				feedback.getId(),
				feedback.getCustomerid(),
				feedback.getTripid(),
				feedback.getBookingid(),
				feedback.getRatingscore(),
				feedback.getComments(),
				feedback.getFeedbackdate());
	}

	public int getId() {
		return id;
	}

	public void setId(int id) {
		this.id = id;
	}

	public int getCustomerid() {
		return customerid;
	}

	public void setCustomerid(int customerid) {
		this.customerid = customerid;
	}

	public int getTripid() {
		return tripid;
	}

	public void setTripid(int tripid) {
		this.tripid = tripid;
	}

	public int getBookingid() {
		return bookingid;
	}

	public void setBookingid(int bookingid) {
		this.bookingid = bookingid;
	}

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

	public LocalDate getFeedbackdate() {
		return feedbackdate;
	}

	public void setFeedbackdate(LocalDate feedbackdate) {
		this.feedbackdate = feedbackdate;
	}
}