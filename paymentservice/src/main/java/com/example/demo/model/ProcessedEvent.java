package com.example.demo.model;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "processed_event")
public class ProcessedEvent {

	@Id
	@Column(name = "event_id", nullable = false, length = 100)
	private String eventId;

	@Column(name = "event_type", nullable = false, length = 64)
	private String eventType;

	@Column(name = "booking_id", nullable = false)
	private int bookingId;

	@Column(name = "processed_at", nullable = false)
	private Instant processedAt;

	public ProcessedEvent() {
	}

	public ProcessedEvent(String eventId, String eventType, int bookingId, Instant processedAt) {
		this.eventId = eventId;
		this.eventType = eventType;
		this.bookingId = bookingId;
		this.processedAt = processedAt;
	}

	public String getEventId() {
		return eventId;
	}

	public void setEventId(String eventId) {
		this.eventId = eventId;
	}

	public String getEventType() {
		return eventType;
	}

	public void setEventType(String eventType) {
		this.eventType = eventType;
	}

	public int getBookingId() {
		return bookingId;
	}

	public void setBookingId(int bookingId) {
		this.bookingId = bookingId;
	}

	public Instant getProcessedAt() {
		return processedAt;
	}

	public void setProcessedAt(Instant processedAt) {
		this.processedAt = processedAt;
	}
}
