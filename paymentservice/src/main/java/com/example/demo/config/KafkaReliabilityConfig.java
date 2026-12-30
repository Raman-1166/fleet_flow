package com.example.demo.config;

import java.util.List;

import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.TopicPartition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.serializer.DeserializationException;
import org.springframework.util.backoff.ExponentialBackOff;

import com.example.demo.exception.InvalidEventException;

@Configuration
public class KafkaReliabilityConfig {

	private static final Logger log = LoggerFactory.getLogger(KafkaReliabilityConfig.class);

	@Bean
	public NewTopic bookingEventsTopic(
			@Value("${app.kafka.topics.booking-events:booking-events}") String topicName,
			@Value("${app.kafka.topics.partitions:3}") int partitions,
			@Value("${app.kafka.topics.replicas:1}") int replicas) {
		return TopicBuilder.name(topicName)
				.partitions(partitions)
				.replicas(replicas)
				.build();
	}

	@Bean
	public NewTopic bookingEventsDltTopic(
			@Value("${app.kafka.topics.booking-events-dlt:booking-events-dlt}") String dltTopicName,
			@Value("${app.kafka.topics.partitions:3}") int partitions,
			@Value("${app.kafka.topics.replicas:1}") int replicas) {
		return TopicBuilder.name(dltTopicName)
				.partitions(partitions)
				.replicas(replicas)
				.build();
	}

	@Bean
	public DefaultErrorHandler kafkaErrorHandler(
			KafkaTemplate<String, String> kafkaTemplate,
			@Value("${app.kafka.topics.booking-events-dlt:booking-events-dlt}") String dltTopicName,
			@Value("${app.kafka.retry.max-attempts:3}") long maxRetries,
			@Value("${app.kafka.retry.initial-interval-ms:1000}") long initialIntervalMs,
			@Value("${app.kafka.retry.multiplier:2.0}") double multiplier,
			@Value("${app.kafka.retry.max-interval-ms:10000}") long maxIntervalMs) {
		DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(
				kafkaTemplate,
				(ConsumerRecord<?, ?> record, Exception ex) -> {
					int partition = record.partition() >= 0 ? record.partition() : 0;
					log.error("Sending failed Kafka record from topic={} partition={} offset={} to DLT={}: {}",
							record.topic(), record.partition(), record.offset(), dltTopicName, ex.getMessage());
					return new TopicPartition(dltTopicName, partition);
				});

		ExponentialBackOff backOff = new ExponentialBackOff(initialIntervalMs, multiplier);
		backOff.setMaxAttempts(maxRetries);
		backOff.setMaxInterval(maxIntervalMs);

		DefaultErrorHandler errorHandler = new DefaultErrorHandler(recoverer, backOff);
		errorHandler.addNotRetryableExceptions(
				InvalidEventException.class,
				DeserializationException.class);
		errorHandler.setRetryListeners((record, ex, deliveryAttempt) -> log.warn(
				"Retrying Kafka record topic={} key={} attempt={} reason={}",
				record.topic(), record.key(), deliveryAttempt, ex.getMessage()));
		return errorHandler;
	}
}