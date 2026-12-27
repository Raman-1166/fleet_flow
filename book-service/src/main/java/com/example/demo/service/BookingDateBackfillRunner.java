package com.example.demo.service;

import java.time.LocalDate;
import java.util.List;

import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.example.demo.dao.BookRepository;
import com.example.demo.model.Booking;

@Component
public class BookingDateBackfillRunner implements CommandLineRunner {

	private final BookRepository bookRepository;

	public BookingDateBackfillRunner(BookRepository bookRepository) {
		this.bookRepository = bookRepository;
	}

	@Override
	@Transactional
	public void run(String... args) {
		List<Booking> legacyBookings = bookRepository.findByStartDateIsNullOrEndDateIsNull();
		if (legacyBookings.isEmpty()) {
			return;
		}
		for (Booking booking : legacyBookings) {
			LocalDate start = booking.getStartDate() != null
					? booking.getStartDate()
					: (booking.getBookingDate() != null ? booking.getBookingDate() : LocalDate.now());
			int days = Math.max(1, booking.getDurationDays());
			LocalDate end = booking.getEndDate() != null
					? booking.getEndDate()
					: start.plusDays(days - 1L);
			booking.setStartDate(start);
			booking.setEndDate(end);
			if (booking.getCurrency() == null || booking.getCurrency().isBlank()) {
				booking.setCurrency("INR");
			}
		}
		bookRepository.saveAll(legacyBookings);
	}
}