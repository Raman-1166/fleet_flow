package com.example.demo.dto;

import java.math.BigDecimal;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public class VehicleRequest {

	@NotBlank(message = "Vehicle name is required")
	@Size(max = 100, message = "Vehicle name must not exceed 100 characters")
	private String vehicleName;

	@NotBlank(message = "Model is required")
	@Size(max = 100, message = "Model must not exceed 100 characters")
	private String model;

	@NotBlank(message = "Vehicle type is required")
	@Size(max = 60, message = "Vehicle type must not exceed 60 characters")
	private String type;

	@NotNull(message = "Daily fee in INR is required")
	@DecimalMin(value = "1.00", message = "Daily fee must be at least 1.00 INR")
	@Digits(integer = 10, fraction = 2, message = "Daily fee can have up to 2 decimal places")
	private BigDecimal dailyFee;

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