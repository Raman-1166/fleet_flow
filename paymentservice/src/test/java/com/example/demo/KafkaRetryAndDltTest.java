package com.example.demo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.PartitionInfo;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.listener.MessageListenerContainer;
import org.springframework.kafka.support.SendResult;

import com.example.demo.config.KafkaReliabilityConfig;
import com.example.demo.exception.InvalidEventException;

class KafkaRetryAndDltTest {

	private KafkaTemplate<String, String> stubDltTemplate(List<ProducerRecord<?, ?>> dltRecords) {
		return new KafkaTemplate<>(new DefaultKafkaProducerFactory<>(Map.of())) {
			@Override
			public CompletableFuture<SendResult<String, String>> send(ProducerRecord<String, String> record) {
				dltRecords.add(record);
				return CompletableFuture.completedFuture(null);
			}
		};
	}

	private Consumer<?, ?> stubConsumer() {
		Consumer<?, ?> mockConsumer = mock(Consumer.class);
		when(mockConsumer.partitionsFor(anyString(), any(Duration.class))).thenAnswer(inv -> {
			String topic = inv.getArgument(0);
			return List.of(
					new PartitionInfo(topic, 0, null, null, null),
					new PartitionInfo(topic, 1, null, null, null),
					new PartitionInfo(topic, 2, null, null, null));
		});
		return mockConsumer;
	}

	@Test
	void retriesTransientErrorAndPublishesToDeadLetterTopicWhenExhausted() {
		List<ProducerRecord<?, ?>> dltRecords = new ArrayList<>();
		KafkaTemplate<String, String> stubTemplate = stubDltTemplate(dltRecords);

		KafkaReliabilityConfig config = new KafkaReliabilityConfig();
		DefaultErrorHandler errorHandler = config.kafkaErrorHandler(
				stubTemplate,
				"booking-events-dlt",
				2L,
				10L,
				1.0,
				10L);

		ConsumerRecord<String, String> consumerRecord =
				new ConsumerRecord<>("booking-events", 1, 5L, "42", "{\"bookingId\":42}");
		Consumer<?, ?> mockConsumer = stubConsumer();
		MessageListenerContainer mockContainer = mock(MessageListenerContainer.class);

		// Delivery 1 -> retries (throws Seek/Listener exception from DefaultErrorHandler)
		assertThatThrownBy(() -> errorHandler.handleRemaining(
				new RuntimeException("Transient DB lock"), List.of(consumerRecord), mockConsumer, mockContainer))
				.isInstanceOf(RuntimeException.class);
		assertThat(dltRecords).isEmpty();

		// Delivery 2 -> still within maxRetries=2
		assertThatThrownBy(() -> errorHandler.handleRemaining(
				new RuntimeException("Transient DB lock"), List.of(consumerRecord), mockConsumer, mockContainer))
				.isInstanceOf(RuntimeException.class);
		assertThat(dltRecords).isEmpty();

		// Delivery 3 (exhausted) -> DeadLetterPublishingRecoverer routes to booking-events-dlt
		errorHandler.handleRemaining(
				new RuntimeException("Transient DB lock"), List.of(consumerRecord), mockConsumer, mockContainer);

		assertThat(dltRecords).hasSize(1);
		assertThat(dltRecords.get(0).topic()).isEqualTo("booking-events-dlt");
		assertThat(dltRecords.get(0).partition()).isEqualTo(1);
		assertThat(dltRecords.get(0).key()).isEqualTo("42");
	}

	@Test
	void sendsNonRetryableInvalidEventImmediatelyToDeadLetterTopic() {
		List<ProducerRecord<?, ?>> dltRecords = new ArrayList<>();
		KafkaTemplate<String, String> stubTemplate = stubDltTemplate(dltRecords);

		KafkaReliabilityConfig config = new KafkaReliabilityConfig();
		DefaultErrorHandler errorHandler = config.kafkaErrorHandler(
				stubTemplate,
				"booking-events-dlt",
				3L,
				10L,
				1.0,
				10L);

		ConsumerRecord<String, String> badRecord =
				new ConsumerRecord<>("booking-events", 0, 9L, "bad", "{corrupt}");
		Consumer<?, ?> mockConsumer = stubConsumer();
		MessageListenerContainer mockContainer = mock(MessageListenerContainer.class);

		errorHandler.handleRemaining(
				new InvalidEventException("Malformed"), List.of(badRecord), mockConsumer, mockContainer);

		assertThat(dltRecords).hasSize(1);
		assertThat(dltRecords.get(0).topic()).isEqualTo("booking-events-dlt");
		assertThat(dltRecords.get(0).value()).isEqualTo("{corrupt}");
	}
}