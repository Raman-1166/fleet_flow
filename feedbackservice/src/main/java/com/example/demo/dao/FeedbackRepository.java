package com.example.demo.dao;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.example.demo.model.Feedback;

public interface FeedbackRepository extends JpaRepository<Feedback, Integer> {
	List<Feedback> findByCustomerid(int customerid);
	boolean existsByBookingid(int bookingid);
	boolean existsByCustomerid(int customerid);
	boolean existsByTripid(int tripid);
}
