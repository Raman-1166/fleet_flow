package com.example.demo.dto;

import java.time.LocalDate;

import com.example.demo.model.Trip;

public class TripResponse {

	private int id;
	private String title;
	private String routeDetails;
	private int vehicleid;
	private int driverid;
	private LocalDate duedate;

	public TripResponse() {
	}

	public TripResponse(int id, String title, String routeDetails, int vehicleid, int driverid, LocalDate duedate) {
		this.id = id;
		this.title = title;
		this.routeDetails = routeDetails;
		this.vehicleid = vehicleid;
		this.driverid = driverid;
		this.duedate = duedate;
	}

	public static TripResponse from(Trip trip) {
		return new TripResponse(
				trip.getId(),
				trip.getTitle(),
				trip.getRouteDetails(),
				trip.getVehicleid(),
				trip.getDriverid(),
				trip.getDuedate());
	}

	public int getId() {
		return id;
	}

	public void setId(int id) {
		this.id = id;
	}

	public String getTitle() {
		return title;
	}

	public void setTitle(String title) {
		this.title = title;
	}

	public String getRouteDetails() {
		return routeDetails;
	}

	public void setRouteDetails(String routeDetails) {
		this.routeDetails = routeDetails;
	}

	public int getVehicleid() {
		return vehicleid;
	}

	public void setVehicleid(int vehicleid) {
		this.vehicleid = vehicleid;
	}

	public int getDriverid() {
		return driverid;
	}

	public void setDriverid(int driverid) {
		this.driverid = driverid;
	}

	public LocalDate getDuedate() {
		return duedate;
	}

	public void setDuedate(LocalDate duedate) {
		this.duedate = duedate;
	}
}