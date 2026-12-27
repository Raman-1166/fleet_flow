package com.example.demo.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.demo.dao.PaymentRepository;
import com.example.demo.dao.ProcessedEventRepository;
import com.example.demo.event.BookingEvent;
import com.example.demo.exception.InvalidEventException;
import com.example.demo.model.Payment;
import com.example.demo.model.ProcessedEvent;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

@Service
public class BookingEventConsumer {

	private static final Logger log = LoggerFactory.getLogger(BookingEventConsumer.class);
	private static final String CURRENCY_INR = "INR";

	private final PaymentRepository paymentRepository;
	private final ProcessedEventRepository processedEventRepository;
	private final ObjectMapper objectMapper;
	private final CancellationRefundHandler cancellationRefundHandler;

	public BookingEventConsumer(
			PaymentRepository paymentRepository,
			ProcessedEventRepository processedEventRepository,
			ObjectMapper objectMapper,
			CancellationRefundHandler cancellationRefundHandler) {
		this.paymentRepository = paymentRepository;
		this.processedEventRepository = processedEventRepository;
		this.objectMapper = objectMapper;
		this.cancellationRefundHandler = cancellationRefundHandler;
	}

	@KafkaListener(
			topics = "${app.kafka.topics.booking-events:booking-events}",
			groupId = "${spring.kafka.consumer.group-id:payment-service-group}")
	@Transactional
	public void handleBookingEvent(String payload) {
		BookingEvent event;
		try {
			event = objectMapper.readValue(payload, BookingEvent.class);
		} catch (JacksonException ex) {
			log.error("Failed to deserialize booking event payload={}: {}", payload, ex.getMessage());
			throw new InvalidEventException("Malformed booking event payload.", ex);
		}

		if (event == null || event.getBookingId() <= 0
				|| event.getEventType() == null || event.getEventType().isBlank()) {
			throw new InvalidEventException("Booking event missing required bookingId or eventType.");
		}

		String eventId = resolveEventId(event);
		if (processedEventRepository.existsById(eventId)) {
			log.info("Skipping already processed Kafka eventId={} ({}) for bookingId={}",
					eventId, event.getEventType(), event.getBookingId());
			return;
		}

		log.info("Consumed Kafka eventId={} {} for bookingId={} customerId={} amount={} {}",
				eventId, event.getEventType(), event.getBookingId(), event.getCustomerId(),
				event.getTotalAmount(), event.getCurrency());

		switch (event.getEventType()) {
			case BookingEvent.TYPE_CREATED -> handleBookingCreated(event);
			case BookingEvent.TYPE_UPDATED -> handleBookingUpdated(event);
			case BookingEvent.TYPE_CANCELLED -> handleBookingCancelled(event);
			default -> throw new InvalidEventException(
					"Unknown booking eventType: " + event.getEventType());
		}

		processedEventRepository.save(
				new ProcessedEvent(eventId, event.getEventType(), event.getBookingId(), Instant.now()));
	}

	private String resolveEventId(BookingEvent event) {
		if (event.getEventId() != null && !event.getEventId().isBlank()) {
			return event.getEventId().trim();
		}
		String timestamp = event.getOccurredAt() != null ? event.getOccurredAt().toString() : "legacy";
		return event.getEventType() + ":" + event.getBookingId() + ":" + timestamp;
	}

	private void handleBookingCreated(BookingEvent event) {
		if ("CANCELLED".equalsIgnoreCase(event.getBookingStatus())) {
			return;
		}
		List<Payment> existing = paymentRepository.findByBookingid(event.getBookingId());
		if (!existing.isEmpty()) {
			log.info("Payment already exists for bookingId={}, skipping duplicate creation", event.getBookingId());
			return;
		}
		Payment payment = new Payment();
		payment.setBookingid(event.getBookingId());
		payment.setCustomerid(event.getCustomerId());
		payment.setAmount(resolveAmount(event.getTotalAmount()));
		payment.setCurrency(CURRENCY_INR);
		payment.setPaymentDate(LocalDate.now());
		payment.setStatus("PENDING");
		Payment saved = paymentRepository.save(payment);
		log.info("Auto-created PENDING paymentId={} for bookingId={} amount={} INR",
				saved.getId(), saved.getBookingid(), saved.getAmount());
	}

	private void handleBookingUpdated(BookingEvent event) {
		if ("CANCELLED".equalsIgnoreCase(event.getBookingStatus())) {
			handleBookingCancelled(event);
			return;
		}
		List<Payment> existing = paymentRepository.findByBookingid(event.getBookingId());
		if (existing.isEmpty()) {
			handleBookingCreated(event);
			return;
		}
		if (event.getTotalAmount() == null) {
			return;
		}
		BigDecimal updatedAmount = resolveAmount(event.getTotalAmount());
		for (Payment payment : existing) {
			if ("PENDING".equalsIgnoreCase(payment.getStatus())) {
				payment.setAmount(updatedAmount);
				payment.setCurrency(CURRENCY_INR);
				paymentRepository.save(payment);
				log.info("Updated PENDING paymentId={} amount={} INR for bookingId={}",
						payment.getId(), updatedAmount, event.getBookingId());
			}
		}
	}

	private void handleBookingCancelled(BookingEvent event) {
		List<Payment> existing = paymentRepository.findByBookingid(event.getBookingId());
		for (Payment payment : existing) {
			String currentStatus = payment.getStatus();
			if ("PAID".equalsIgnoreCase(currentStatus)) {
				// Never mark REFUNDED locally without gateway confirmation.
				cancellationRefundHandler.handlePaidBookingCancellation(payment);
			} else if ("PENDING".equalsIgnoreCase(currentStatus)) {
				payment.setStatus("CANCELLED");
				payment.setPaymentDate(LocalDate.now());
				paymentRepository.save(payment);
				log.info("Marked paymentId={} CANCELLED after bookingId={} cancellation",
						payment.getId(), event.getBookingId());
			}
		}
	}

	private BigDecimal resolveAmount(BigDecimal totalAmount) {
		if (totalAmount == null || totalAmount.compareTo(BigDecimal.ZERO) < 0) {
			return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
		}
		return totalAmount.setScale(2, RoundingMode.HALF_UP);
	}
}
