package com.example.demo.dao;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.example.demo.model.OutboxEvent;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, Long> {
	List<OutboxEvent> findTop50ByStatusAndNextAttemptAtLessThanEqualOrderByIdAsc(String status, Instant now);
	List<OutboxEvent> findByAggregateIdOrderByIdAsc(String aggregateId);
	List<OutboxEvent> findByStatusOrderByIdAsc(String status);
	Optional<OutboxEvent> findByEventId(String eventId);
	void deleteByAggregateId(String aggregateId);
}