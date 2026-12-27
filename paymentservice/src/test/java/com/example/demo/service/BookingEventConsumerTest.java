package com.example.demo.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.example.demo.dao.PaymentRepository;
import com.example.demo.dao.ProcessedEventRepository;
import com.example.demo.event.BookingEvent;
import com.example.demo.exception.InvalidEventException;
import com.example.demo.model.Payment;
import com.example.demo.model.ProcessedEvent;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

class BookingEventConsumerTest {

	private List<Payment> store;
	private Map<String, ProcessedEvent> processedStore;
	private AtomicInteger seq;
	private AtomicBoolean confirmGatewayRefund;
	private ObjectMapper objectMapper;
	private BookingEventConsumer consumer;

	@BeforeEach
	void setUp() {
		store = new ArrayList<>();
		processedStore = new HashMap<>();
		seq = new AtomicInteger(1);
		confirmGatewayRefund = new AtomicBoolean(true);
		PaymentRepository inMemoryRepo = (PaymentRepository) Proxy.newProxyInstance(
				PaymentRepository.class.getClassLoader(),
				new Class<?>[] { PaymentRepository.class },
				(proxy, method, args) -> {
					if ("findByBookingid".equals(method.getName())) {
						int bookingId = (int) args[0];
						return store.stream().filter(p -> p.getBookingid() == bookingId).toList();
					}
					if ("save".equals(method.getName())) {
						Payment payment = (Payment) args[0];
						if (payment.getId() == 0) {
							payment.setId(seq.getAndIncrement());
							store.add(payment);
						} else {
							store.removeIf(p -> p.getId() == payment.getId());
							store.add(payment);
						}
						return payment;
					}
					throw new UnsupportedOperationException("Unexpected call: " + method.getName());
				});
		ProcessedEventRepository inMemoryProcessedRepo = (ProcessedEventRepository) Proxy.newProxyInstance(
				ProcessedEventRepository.class.getClassLoader(),
				new Class<?>[] { ProcessedEventRepository.class },
				(proxy, method, args) -> {
					if ("existsById".equals(method.getName())) {
						return processedStore.containsKey((String) args[0]);
					}
					if ("save".equals(method.getName())) {
						ProcessedEvent pe = (ProcessedEvent) args[0];
						processedStore.put(pe.getEventId(), pe);
						return pe;
					}
					throw new UnsupportedOperationException("Unexpected call: " + method.getName());
				});

		objectMapper = JsonMapper.builder().build();
		CancellationRefundHandler refundHandler = payment -> {
			if (confirmGatewayRefund.get()) {
				payment.setStatus("REFUNDED");
				payment.setRefundStatus("processed");
				payment.setRazorpayRefundId("rfnd_test_123");
			}
		};
		consumer = new BookingEventConsumer(inMemoryRepo, inMemoryProcessedRepo, objectMapper, refundHandler);
	}

	@Test
	void createsPendingPaymentInInrBigDecimalAndSkipsRedeliveredEventId() {
		BookingEvent event = new BookingEvent();
		event.setEventId("evt-idempotent-12");
		event.setEventType(BookingEvent.TYPE_CREATED);
		event.setBookingId(12);
		event.setCustomerId(4);
		event.setTotalAmount(new BigDecimal("2450.50"));
		event.setCurrency("INR");
		event.setBookingStatus("BOOKED");
		event.setBookingDate(LocalDate.of(2026, 12, 18));

		String json = objectMapper.writeValueAsString(event);
		consumer.handleBookingEvent(json);

		assertThat(store).hasSize(1);
		assertThat(processedStore).containsKey("evt-idempotent-12");
		Payment saved = store.get(0);
		assertThat(saved.getBookingid()).isEqualTo(12);
		assertThat(saved.getCustomerid()).isEqualTo(4);
		assertThat(saved.getAmount()).isEqualByComparingTo("2450.50");
		assertThat(saved.getCurrency()).isEqualTo("INR");
		assertThat(saved.getStatus()).isEqualTo("PENDING");

		// Duplicate redelivery of same eventId is ignored idempotently even if payment list changes
		store.clear();
		consumer.handleBookingEvent(json);
		assertThat(store).isEmpty();
	}

	@Test
	void skipsDuplicateCreationWhenPaymentAlreadyExists() {
		Payment existing = new Payment();
		existing.setId(5);
		existing.setBookingid(12);
		existing.setAmount(new BigDecimal("240.00"));
		existing.setStatus("PENDING");
		store.add(existing);

		BookingEvent event = new BookingEvent();
		event.setEventId("evt-dup-12");
		event.setEventType(BookingEvent.TYPE_CREATED);
		event.setBookingId(12);
		event.setCustomerId(4);
		event.setTotalAmount(new BigDecimal("240.00"));
		event.setBookingStatus("BOOKED");

		consumer.handleBookingEvent(objectMapper.writeValueAsString(event));

		assertThat(store).hasSize(1);
		assertThat(processedStore).containsKey("evt-dup-12");
	}

	@Test
	void updatesPendingPaymentAmountOnBookingUpdated() {
		Payment existing = new Payment();
		existing.setId(5);
		existing.setBookingid(12);
		existing.setAmount(new BigDecimal("1600.00"));
		existing.setStatus("PENDING");
		store.add(existing);

		BookingEvent event = new BookingEvent();
		event.setEventId("evt-upd-12");
		event.setEventType(BookingEvent.TYPE_UPDATED);
		event.setBookingId(12);
		event.setCustomerId(4);
		event.setTotalAmount(new BigDecimal("3200.75"));
		event.setBookingStatus("BOOKED");

		consumer.handleBookingEvent(objectMapper.writeValueAsString(event));

		assertThat(store).hasSize(1);
		assertThat(store.get(0).getAmount()).isEqualByComparingTo("3200.75");
	}

	@Test
	void marksPaidRefundedOnlyWhenGatewayConfirmsAndCancelsPendingOnBookingCancelled() {
		Payment paid = new Payment();
		paid.setId(1);
		paid.setBookingid(15);
		paid.setStatus("PAID");
		paid.setRazorpayPaymentId("pay_test_abc");
		store.add(paid);

		Payment pending = new Payment();
		pending.setId(2);
		pending.setBookingid(15);
		pending.setStatus("PENDING");
		store.add(pending);

		confirmGatewayRefund.set(false);
		BookingEvent firstCancel = new BookingEvent();
		firstCancel.setEventId("evt-cancel-15-a");
		firstCancel.setEventType(BookingEvent.TYPE_CANCELLED);
		firstCancel.setBookingId(15);
		firstCancel.setBookingStatus("CANCELLED");

		consumer.handleBookingEvent(objectMapper.writeValueAsString(firstCancel));

		assertThat(paid.getStatus()).isEqualTo("PAID");
		assertThat(pending.getStatus()).isEqualTo("CANCELLED");

		confirmGatewayRefund.set(true);
		BookingEvent secondCancel = new BookingEvent();
		secondCancel.setEventId("evt-cancel-15-b");
		secondCancel.setEventType(BookingEvent.TYPE_CANCELLED);
		secondCancel.setBookingId(15);
		secondCancel.setBookingStatus("CANCELLED");

		consumer.handleBookingEvent(objectMapper.writeValueAsString(secondCancel));
		assertThat(paid.getStatus()).isEqualTo("REFUNDED");
	}

	@Test
	void throwsInvalidEventExceptionForMalformedJsonSoDltCanRecover() {
		assertThatThrownBy(() -> consumer.handleBookingEvent("{not-json"))
				.isInstanceOf(InvalidEventException.class);
		assertThat(processedStore).isEmpty();
	}
}
