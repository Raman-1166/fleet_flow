package com.example.demo.dto;

import com.example.demo.model.Driver;

public class DriverResponse {

	private int id;
	private String name;
	private String email;
	private String licenseNumber;
	private String specialization;

	public DriverResponse() {
	}

	public DriverResponse(int id, String name, String email, String licenseNumber, String specialization) {
		this.id = id;
		this.name = name;
		this.email = email;
		this.licenseNumber = licenseNumber;
		this.specialization = specialization;
	}

	public static DriverResponse from(Driver driver) {
		return new DriverResponse(
				driver.getId(),
				driver.getName(),
				driver.getEmail(),
				driver.getLicenseNumber(),
				driver.getSpecialization());
	}

	public int getId() {
		return id;
	}

	public void setId(int id) {
		this.id = id;
	}

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public String getEmail() {
		return email;
	}

	public void setEmail(String email) {
		this.email = email;
	}

	public String getLicenseNumber() {
		return licenseNumber;
	}

	public void setLicenseNumber(String licenseNumber) {
		this.licenseNumber = licenseNumber;
	}

	public String getSpecialization() {
		return specialization;
	}

	public void setSpecialization(String specialization) {
		this.specialization = specialization;
	}
}