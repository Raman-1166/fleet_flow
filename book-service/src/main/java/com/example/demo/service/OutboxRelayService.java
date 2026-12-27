package com.example.demo.service;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.demo.dao.OutboxEventRepository;
import com.example.demo.model.OutboxEvent;

import jakarta.annotation.PreDestroy;

@Service
public class OutboxRelayService {

	private static final Logger log = LoggerFactory.getLogger(OutboxRelayService.class);

	private final OutboxEventRepository outboxEventRepository;
	private final KafkaTemplate<String, String> kafkaTemplate;
	private final String dltTopicName;
	private final long backoffBaseSeconds;
	private final long sendTimeoutSeconds;
	private final ExecutorService relayExecutor;

	public OutboxRelayService(
			OutboxEventRepository outboxEventRepository,
			KafkaTemplate<String, String> kafkaTemplate,
			@Value("${app.kafka.topics.booking-events-dlt:booking-events-dlt}") String dltTopicName,
			@Value("${app.outbox.backoff-base-seconds:5}") long backoffBaseSeconds,
			@Value("${app.outbox.send-timeout-seconds:5}") long sendTimeoutSeconds) {
		this.outboxEventRepository = outboxEventRepository;
		this.kafkaTemplate = kafkaTemplate;
		this.dltTopicName = dltTopicName;
		this.backoffBaseSeconds = backoffBaseSeconds;
		this.sendTimeoutSeconds = sendTimeoutSeconds;
		// Dedicated thread retaining Spring Boot's LaunchedClassLoader (ForkJoinPool.commonPool lacks it in fat JARs).
		ClassLoader serviceClassLoader = OutboxRelayService.class.getClassLoader();
		this.relayExecutor = Executors.newSingleThreadExecutor(runnable -> {
			Thread t = new Thread(runnable, "outbox-relay-worker");
			t.setDaemon(true);
			t.setContextClassLoader(serviceClassLoader);
			return t;
		});
	}

	@PreDestroy
	public void shutdown() {
		relayExecutor.shutdownNow();
	}

	@Scheduled(fixedDelayString = "${app.outbox.poll-delay-ms:3000}")
	public void relayDueEvents() {
		List<OutboxEvent> due = outboxEventRepository
				.findTop50ByStatusAndNextAttemptAtLessThanEqualOrderByIdAsc(
						OutboxEvent.STATUS_PENDING, Instant.now());
		for (OutboxEvent event : due) {
			relaySingle(event.getId());
		}
	}

	public void triggerAsyncRelay(Long outboxId) {
		if (outboxId == null) {
			return;
		}
		relayExecutor.execute(() -> relaySingle(outboxId));
	}

	@Transactional
	public synchronized void relaySingle(Long outboxId) {
		OutboxEvent event = outboxEventRepository.findById(outboxId).orElse(null);
		if (event == null || !OutboxEvent.STATUS_PENDING.equals(event.getStatus())) {
			return;
		}

		try {
			SendResult<String, String> result = kafkaTemplate
					.send(event.getTopic(), event.getMessageKey(), event.getPayload())
					.get(sendTimeoutSeconds, TimeUnit.SECONDS);

			event.setStatus(OutboxEvent.STATUS_SENT);
			event.setSentAt(Instant.now());
			event.setLastError(null);
			outboxEventRepository.save(event);

			if (result != null && result.getRecordMetadata() != null) {
				log.info("Outbox sent eventId={} ({}) for bookingId={} partition={} offset={}",
						event.getEventId(), event.getEventType(), event.getAggregateId(),
						result.getRecordMetadata().partition(), result.getRecordMetadata().offset());
			}
		} catch (Throwable ex) {
			handlePublishFailure(event, ex);
		}
	}

	private void handlePublishFailure(OutboxEvent event, Throwable ex) {
		int nextRetryCount = event.getRetryCount() + 1;
		event.setRetryCount(nextRetryCount);
		event.setLastError(truncateError(ex.getMessage()));

		if (nextRetryCount >= event.getMaxRetries()) {
			publishToDeadLetterTopic(event);
			event.setStatus(OutboxEvent.STATUS_FAILED);
			outboxEventRepository.save(event);
			log.error("Outbox dead-lettered eventId={} ({}) after {} attempts: {}",
					event.getEventId(), event.getEventType(), nextRetryCount, event.getLastError());
			return;
		}

		long delaySeconds = backoffBaseSeconds * (1L << Math.min(nextRetryCount - 1, 6));
		event.setNextAttemptAt(Instant.now().plusSeconds(delaySeconds));
		outboxEventRepository.save(event);
		log.warn("Outbox publish failed for eventId={} (attempt {}/{}), next retry in {}s: {}",
				event.getEventId(), nextRetryCount, event.getMaxRetries(), delaySeconds, event.getLastError());
	}

	private void publishToDeadLetterTopic(OutboxEvent event) {
		try {
			kafkaTemplate.send(dltTopicName, event.getMessageKey(), event.getPayload())
					.get(2, TimeUnit.SECONDS);
		} catch (Exception dltEx) {
			log.warn("Unable to forward failed outbox eventId={} to DLT {}: {}",
					event.getEventId(), dltTopicName, dltEx.getMessage());
		}
	}

	private String truncateError(String raw) {
		if (raw == null || raw.isBlank()) {
			return "Kafka publish failed";
		}
		return raw.length() <= 500 ? raw : raw.substring(0, 500);
	}
}