package com.example.demo.dao;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import com.example.demo.model.Payment;

import jakarta.persistence.LockModeType;

public interface PaymentRepository extends JpaRepository<Payment, Integer> {
	List<Payment> findByBookingid(int bookingid);
	List<Payment> findByCustomerid(int customerid);
	boolean existsByBookingid(int bookingid);
	boolean existsByCustomerid(int customerid);
	Optional<Payment> findFirstByRazorpayOrderId(String razorpayOrderId);
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<Payment> findFirstByRazorpayOrderIdOrderByIdAsc(String razorpayOrderId);
	Optional<Payment> findFirstByRazorpayPaymentId(String razorpayPaymentId);
	Optional<Payment> findFirstByRazorpayRefundId(String razorpayRefundId);
}
