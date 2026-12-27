package com.example.demo.dao;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.example.demo.model.Driver;

public interface DriverRepository extends JpaRepository<Driver, Integer> {
	boolean existsByEmailIgnoreCase(String email);
	Optional<Driver> findFirstByEmailIgnoreCase(String email);
	boolean existsByLicenseNumberIgnoreCase(String licenseNumber);
	Optional<Driver> findFirstByLicenseNumberIgnoreCase(String licenseNumber);
}
