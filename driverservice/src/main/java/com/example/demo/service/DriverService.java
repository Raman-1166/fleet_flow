package com.example.demo.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.demo.client.TripClient;
import com.example.demo.dao.DriverRepository;
import com.example.demo.dto.DriverRequest;
import com.example.demo.dto.DriverResponse;
import com.example.demo.exception.ConflictException;
import com.example.demo.exception.DownstreamServiceUnavailableException;
import com.example.demo.exception.ForbiddenOperationException;
import com.example.demo.exception.ResourceNotFoundException;
import com.example.demo.model.Driver;

import feign.FeignException;

@Service
public class DriverService {

	private final DriverRepository driverRepository;
	private final TripClient tripClient;

	public DriverService(DriverRepository driverRepository, TripClient tripClient) {
		this.driverRepository = driverRepository;
		this.tripClient = tripClient;
	}

	public List<DriverResponse> findAll() {
		return driverRepository.findAll().stream()
				.map(DriverResponse::from)
				.toList();
	}

	public DriverResponse findById(int id) {
		Driver driver = driverRepository.findById(id)
				.orElseThrow(() -> new ResourceNotFoundException("Driver #" + id + " not found."));
		return DriverResponse.from(driver);
	}

	@Transactional
	public DriverResponse create(DriverRequest request) {
		String email = request.getEmail().trim().toLowerCase();
		String license = request.getLicenseNumber().trim();

		if (driverRepository.existsByEmailIgnoreCase(email)) {
			throw new ConflictException("A driver with this email already exists.");
		}
		if (driverRepository.existsByLicenseNumberIgnoreCase(license)) {
			throw new ConflictException("A driver with this license number already exists.");
		}

		Driver driver = new Driver();
		driver.setName(request.getName().trim());
		driver.setEmail(email);
		driver.setLicenseNumber(license);
		driver.setSpecialization(request.getSpecialization().trim());
		return DriverResponse.from(driverRepository.save(driver));
	}

	@Transactional
	public DriverResponse update(int id, DriverRequest request) {
		Driver existing = driverRepository.findById(id)
				.orElseThrow(() -> new ResourceNotFoundException("Driver #" + id + " not found."));

		String email = request.getEmail().trim().toLowerCase();
		String license = request.getLicenseNumber().trim();

		driverRepository.findFirstByEmailIgnoreCase(email)
				.filter(other -> other.getId() != id)
				.ifPresent(other -> {
					throw new ConflictException("Another driver is already using this email address.");
				});
		driverRepository.findFirstByLicenseNumberIgnoreCase(license)
				.filter(other -> other.getId() != id)
				.ifPresent(other -> {
					throw new ConflictException("Another driver already has this license number.");
				});

		existing.setName(request.getName().trim());
		existing.setEmail(email);
		existing.setLicenseNumber(license);
		existing.setSpecialization(request.getSpecialization().trim());
		return DriverResponse.from(driverRepository.save(existing));
	}

	@Transactional
	public void delete(int id) {
		if (!driverRepository.existsById(id)) {
			throw new ResourceNotFoundException("Driver #" + id + " not found.");
		}
		boolean hasTrips;
		try {
			hasTrips = tripClient.existsByDriverid(id);
		} catch (FeignException.Forbidden | FeignException.Unauthorized ex) {
			throw new ForbiddenOperationException("You do not have permission to verify dependent trips.");
		} catch (FeignException | DownstreamServiceUnavailableException ex) {
			throw new ConflictException("Unable to verify dependent trips; driver deletion blocked.");
		}
		if (hasTrips) {
			throw new ConflictException(
					"Cannot delete driver #" + id + " because scheduled or historical trips depend on this driver.");
		}
		driverRepository.deleteById(id);
	}
}