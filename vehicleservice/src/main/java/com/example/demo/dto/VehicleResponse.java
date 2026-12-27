package com.example.demo.dto;

import java.math.BigDecimal;

import com.example.demo.model.Vehicle;

public class VehicleResponse {

	private int id;
	private String vehicleName;
	private String model;
	private String type;
	private BigDecimal dailyFee;

	public VehicleResponse() {
	}

	public VehicleResponse(int id, String vehicleName, String model, String type, BigDecimal dailyFee) {
		this.id = id;
		this.vehicleName = vehicleName;
		this.model = model;
		this.type = type;
		this.dailyFee = dailyFee;
	}

	public static VehicleResponse from(Vehicle vehicle) {
		return new VehicleResponse(
				vehicle.getId(),
				vehicle.getVehicleName(),
				vehicle.getModel(),
				vehicle.getType(),
				vehicle.getDailyFee());
	}

	public int getId() {
		return id;
	}

	public void setId(int id) {
		this.id = id;
	}

	public String getVehicleName() {
		return vehicleName;
	}

	public void setVehicleName(String vehicleName) {
		this.vehicleName = vehicleName;
	}

	public String getModel() {
		return model;
	}

	public void setModel(String model) {
		this.model = model;
	}

	public String getType() {
		return type;
	}

	public void setType(String type) {
		this.type = type;
	}

	public BigDecimal getDailyFee() {
		return dailyFee;
	}

	public void setDailyFee(BigDecimal dailyFee) {
		this.dailyFee = dailyFee;
	}
}