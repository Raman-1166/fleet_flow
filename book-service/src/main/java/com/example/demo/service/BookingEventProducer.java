package com.example.demo.service;

import java.time.Instant;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.example.demo.dao.OutboxEventRepository;
import com.example.demo.event.BookingEvent;
import com.example.demo.model.Booking;
import com.example.demo.model.OutboxEvent;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

@Service
public class BookingEventProducer {

	private static final String AGGREGATE_BOOKING = "BOOKING";

	private final OutboxEventRepository outboxEventRepository;
	private final OutboxRelayService outboxRelayService;
	private final ObjectMapper objectMapper;
	private final String topicName;
	private final int maxRetries;

	public BookingEventProducer(
			OutboxEventRepository outboxEventRepository,
			OutboxRelayService outboxRelayService,
			ObjectMapper objectMapper,
			@Value("${app.kafka.topics.booking-events:booking-events}") String topicName,
			@Value("${app.outbox.max-retries:5}") int maxRetries) {
		this.outboxEventRepository = outboxEventRepository;
		this.outboxRelayService = outboxRelayService;
		this.objectMapper = objectMapper;
		this.topicName = topicName;
		this.maxRetries = maxRetries;
	}

	@Transactional
	public OutboxEvent enqueueBookingCreated(Booking booking) {
		return enqueue(BookingEvent.TYPE_CREATED, booking);
	}

	@Transactional
	public OutboxEvent enqueueBookingUpdated(Booking booking) {
		return enqueue(BookingEvent.TYPE_UPDATED, booking);
	}

	@Transactional
	public OutboxEvent enqueueBookingCancelled(Booking booking) {
		return enqueue(BookingEvent.TYPE_CANCELLED, booking);
	}

	// Backward-compatible method aliases
	@Transactional
	public void publishBookingCreated(Booking booking) {
		enqueueBookingCreated(booking);
	}

	@Transactional
	public void publishBookingUpdated(Booking booking) {
		enqueueBookingUpdated(booking);
	}

	@Transactional
	public void publishBookingCancelled(Booking booking) {
		enqueueBookingCancelled(booking);
	}

	private OutboxEvent enqueue(String eventType, Booking booking) {
		if (booking == null) {
			return null;
		}
		String eventId = UUID.randomUUID().toString();
		BookingEvent event = new BookingEvent();
		event.setEventId(eventId);
		event.setEventType(eventType);
		event.setBookingId(booking.getId());
		event.setCustomerId(booking.getCustomerid());
		event.setVehicleId(booking.getVehicleid());
		event.setDurationDays(booking.getDurationDays());
		event.setTotalAmount(booking.getTotalAmount());
		event.setCurrency(booking.getCurrency());
		event.setBookingStatus(booking.getStatus());
		event.setBookingDate(booking.getBookingDate());
		event.setStartDate(booking.getStartDate());
		event.setEndDate(booking.getEndDate());
		event.setOccurredAt(Instant.now());

		String payload;
		try {
			payload = objectMapper.writeValueAsString(event);
		} catch (JacksonException ex) {
			throw new IllegalStateException("Failed to serialize booking outbox event", ex);
		}

		OutboxEvent record = new OutboxEvent();
		record.setEventId(eventId);
		record.setAggregateType(AGGREGATE_BOOKING);
		record.setAggregateId(String.valueOf(booking.getId()));
		record.setEventType(eventType);
		record.setTopic(topicName);
		record.setMessageKey(String.valueOf(booking.getId()));
		record.setPayload(payload);
		record.setStatus(OutboxEvent.STATUS_PENDING);
		record.setRetryCount(0);
		record.setMaxRetries(maxRetries);
		Instant now = Instant.now();
		record.setCreatedAt(now);
		record.setNextAttemptAt(now);

		OutboxEvent saved = outboxEventRepository.save(record);
		final Long outboxId = saved.getId();

		if (TransactionSynchronizationManager.isSynchronizationActive()) {
			TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
				@Override
				public void afterCommit() {
					outboxRelayService.triggerAsyncRelay(outboxId);
				}
			});
		} else {
			outboxRelayService.triggerAsyncRelay(outboxId);
		}
		return saved;
	}
}
