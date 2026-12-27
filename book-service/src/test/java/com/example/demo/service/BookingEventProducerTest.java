package com.example.demo.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;

import com.example.demo.dao.OutboxEventRepository;
import com.example.demo.event.BookingEvent;
import com.example.demo.model.Booking;
import com.example.demo.model.OutboxEvent;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

class BookingEventProducerTest {

	private record SentRecord(String topic, String key, String payload) {}

	private List<SentRecord> sentRecords;
	private List<OutboxEvent> outboxStore;
	private AtomicLong outboxSeq;
	private AtomicBoolean failNextSend;
	private ObjectMapper objectMapper;
	private OutboxRelayService relayService;
	private BookingEventProducer producer;

	@BeforeEach
	void setUp() {
		sentRecords = new ArrayList<>();
		outboxStore = new ArrayList<>();
		outboxSeq = new AtomicLong(1);
		failNextSend = new AtomicBoolean(false);

		OutboxEventRepository inMemoryOutboxRepo = (OutboxEventRepository) Proxy.newProxyInstance(
				OutboxEventRepository.class.getClassLoader(),
				new Class<?>[] { OutboxEventRepository.class },
				(proxy, method, args) -> {
					switch (method.getName()) {
						case "save" -> {
							OutboxEvent e = (OutboxEvent) args[0];
							if (e.getId() == null) {
								e.setId(outboxSeq.getAndIncrement());
								outboxStore.add(e);
							} else {
								outboxStore.removeIf(item -> item.getId().equals(e.getId()));
								outboxStore.add(e);
							}
							return e;
						}
						case "findById" -> {
							Long id = (Long) args[0];
							return outboxStore.stream().filter(item -> item.getId().equals(id)).findFirst();
						}
						case "findTop50ByStatusAndNextAttemptAtLessThanEqualOrderByIdAsc" -> {
							String status = (String) args[0];
							Instant now = (Instant) args[1];
							return outboxStore.stream()
									.filter(item -> status.equals(item.getStatus())
											&& !item.getNextAttemptAt().isAfter(now))
									.toList();
						}
						default -> throw new UnsupportedOperationException("Unexpected call: " + method.getName());
					}
				});

		KafkaTemplate<String, String> stubTemplate = new KafkaTemplate<>(
				new DefaultKafkaProducerFactory<>(Map.of())) {
			@Override
			public CompletableFuture<SendResult<String, String>> send(String topic, String key, String data) {
				if (failNextSend.get() && !"booking-events-dlt".equals(topic)) {
					return CompletableFuture.failedFuture(new RuntimeException("Simulated Kafka broker unavailable"));
				}
				sentRecords.add(new SentRecord(topic, key, data));
				return CompletableFuture.completedFuture(null);
			}
		};

		objectMapper = JsonMapper.builder().build();
		relayService = new OutboxRelayService(inMemoryOutboxRepo, stubTemplate, "booking-events-dlt", 5, 2) {
			@Override
			public void triggerAsyncRelay(Long outboxId) {
				// Let unit tests explicitly drive relay timing
			}
		};
		producer = new BookingEventProducer(inMemoryOutboxRepo, relayService, objectMapper, "booking-events", 3);
	}

	@Test
	void writesOutboxEventAndRelaysBookingCreatedToKafka() {
		Booking booking = new Booking();
		booking.setId(42);
		booking.setCustomerid(7);
		booking.setVehicleid(3);
		booking.setDurationDays(2);
		booking.setTotalAmount(BigDecimal.valueOf(160));
		booking.setCurrency("INR");
		booking.setStatus("BOOKED");
		booking.setBookingDate(LocalDate.of(2026, 12, 18));
		booking.setStartDate(LocalDate.of(2026, 12, 20));
		booking.setEndDate(LocalDate.of(2026, 12, 21));

		OutboxEvent enqueued = producer.enqueueBookingCreated(booking);
		assertThat(enqueued.getStatus()).isEqualTo(OutboxEvent.STATUS_PENDING);
		assertThat(outboxStore).hasSize(1);

		relayService.relayDueEvents();

		assertThat(enqueued.getStatus()).isEqualTo(OutboxEvent.STATUS_SENT);
		assertThat(enqueued.getSentAt()).isNotNull();
		assertThat(sentRecords).hasSize(1);
		SentRecord record = sentRecords.get(0);
		assertThat(record.topic()).isEqualTo("booking-events");
		assertThat(record.key()).isEqualTo("42");

		BookingEvent event = objectMapper.readValue(record.payload(), BookingEvent.class);
		assertThat(event.getEventType()).isEqualTo(BookingEvent.TYPE_CREATED);
		assertThat(event.getBookingId()).isEqualTo(42);
		assertThat(event.getCustomerId()).isEqualTo(7);
		assertThat(event.getVehicleId()).isEqualTo(3);
		assertThat(event.getTotalAmount()).isEqualByComparingTo("160");
		assertThat(event.getCurrency()).isEqualTo("INR");
		assertThat(event.getStartDate()).isEqualTo(LocalDate.of(2026, 12, 20));
		assertThat(event.getEndDate()).isEqualTo(LocalDate.of(2026, 12, 21));
		assertThat(event.getBookingStatus()).isEqualTo("BOOKED");
	}

	@Test
	void retriesWithBackoffAndDeadLettersAfterMaxRetries() {
		Booking booking = new Booking();
		booking.setId(99);
		booking.setCustomerid(5);
		booking.setVehicleid(2);
		booking.setDurationDays(1);
		booking.setTotalAmount(BigDecimal.valueOf(80));
		booking.setStatus("CANCELLED");

		OutboxEvent event = producer.enqueueBookingCancelled(booking);
		failNextSend.set(true);

		// Attempt 1 -> retryCount=1, stays PENDING with future nextAttemptAt
		relayService.relaySingle(event.getId());
		assertThat(event.getStatus()).isEqualTo(OutboxEvent.STATUS_PENDING);
		assertThat(event.getRetryCount()).isEqualTo(1);
		assertThat(event.getLastError()).contains("Simulated Kafka broker unavailable");

		// Attempt 2 -> retryCount=2, stays PENDING
		relayService.relaySingle(event.getId());
		assertThat(event.getStatus()).isEqualTo(OutboxEvent.STATUS_PENDING);
		assertThat(event.getRetryCount()).isEqualTo(2);

		// Attempt 3 (maxRetries=3) -> FAILED and forwarded to booking-events-dlt
		relayService.relaySingle(event.getId());
		assertThat(event.getStatus()).isEqualTo(OutboxEvent.STATUS_FAILED);
		assertThat(event.getRetryCount()).isEqualTo(3);
		assertThat(sentRecords).hasSize(1);
		assertThat(sentRecords.get(0).topic()).isEqualTo("booking-events-dlt");
		assertThat(sentRecords.get(0).key()).isEqualTo("99");
	}

	@Test
	void asyncRelayThreadRetainsServiceClassLoader() throws Exception {
		AtomicReference<ClassLoader> observedTccl = new AtomicReference<>();
		CountDownLatch latch = new CountDownLatch(1);
		OutboxRelayService realAsyncRelay = new OutboxRelayService(
				(OutboxEventRepository) Proxy.newProxyInstance(
						OutboxEventRepository.class.getClassLoader(),
						new Class<?>[] { OutboxEventRepository.class },
						(proxy, method, args) -> {
							if ("findById".equals(method.getName())) {
								observedTccl.set(Thread.currentThread().getContextClassLoader());
								latch.countDown();
								return Optional.empty();
							}
							return null;
						}),
				new KafkaTemplate<>(new DefaultKafkaProducerFactory<>(Map.of())),
				"booking-events-dlt",
				5,
				2);
		try {
			realAsyncRelay.triggerAsyncRelay(77L);
			assertThat(latch.await(5, TimeUnit.SECONDS)).isTrue();
			assertThat(observedTccl.get()).isSameAs(OutboxRelayService.class.getClassLoader());
		} finally {
			realAsyncRelay.shutdown();
		}
	}
}
