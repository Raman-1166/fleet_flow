package com.example.demo.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public class DriverRequest {

	@NotBlank(message = "Driver name is required")
	@Size(max = 100, message = "Driver name must not exceed 100 characters")
	private String name;

	@NotBlank(message = "Email is required")
	@Email(message = "Enter a valid email address")
	private String email;

	@NotBlank(message = "License number is required")
	@Pattern(regexp = "^[A-Za-z0-9\\- ]{4,32}$", message = "License number must be 4 to 32 alphanumeric characters")
	private String licenseNumber;

	@NotBlank(message = "Specialization is required")
	@Size(max = 100, message = "Specialization must not exceed 100 characters")
	private String specialization;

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