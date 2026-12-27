package com.example.demo.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.example.demo.model.Booking;

public class BookingResponse {

	private int id;
	private int customerid;
	private int vehicleid;
	private LocalDate bookingDate;
	private LocalDate startDate;
	private LocalDate endDate;
	private int durationDays;
	private String status;
	private BigDecimal totalAmount;
	private String currency;

	public BookingResponse() {
	}

	public static BookingResponse from(Booking booking) {
		BookingResponse dto = new BookingResponse();
		dto.setId(booking.getId());
		dto.setCustomerid(booking.getCustomerid());
		dto.setVehicleid(booking.getVehicleid());
		dto.setBookingDate(booking.getBookingDate());
		dto.setStartDate(booking.getStartDate());
		dto.setEndDate(booking.getEndDate());
		dto.setDurationDays(booking.getDurationDays());
		dto.setStatus(booking.getStatus());
		dto.setTotalAmount(booking.getTotalAmount());
		dto.setCurrency(booking.getCurrency());
		return dto;
	}

	public int getId() {
		return id;
	}

	public void setId(int id) {
		this.id = id;
	}

	public int getCustomerid() {
		return customerid;
	}

	public void setCustomerid(int customerid) {
		this.customerid = customerid;
	}

	public int getVehicleid() {
		return vehicleid;
	}

	public void setVehicleid(int vehicleid) {
		this.vehicleid = vehicleid;
	}

	public LocalDate getBookingDate() {
		return bookingDate;
	}

	public void setBookingDate(LocalDate bookingDate) {
		this.bookingDate = bookingDate;
	}

	public LocalDate getStartDate() {
		return startDate;
	}

	public void setStartDate(LocalDate startDate) {
		this.startDate = startDate;
	}

	public LocalDate getEndDate() {
		return endDate;
	}

	public void setEndDate(LocalDate endDate) {
		this.endDate = endDate;
	}

	public int getDurationDays() {
		return durationDays;
	}

	public void setDurationDays(int durationDays) {
		this.durationDays = durationDays;
	}

	public String getStatus() {
		return status;
	}

	public void setStatus(String status) {
		this.status = status;
	}

	public BigDecimal getTotalAmount() {
		return totalAmount;
	}

	public void setTotalAmount(BigDecimal totalAmount) {
		this.totalAmount = totalAmount;
	}

	public String getCurrency() {
		return currency;
	}

	public void setCurrency(String currency) {
		this.currency = currency;
	}
}