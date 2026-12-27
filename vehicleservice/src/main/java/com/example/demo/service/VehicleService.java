package com.example.demo.service;

import java.math.RoundingMode;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.demo.client.BookClient;
import com.example.demo.client.TripClient;
import com.example.demo.dao.VehicleRepository;
import com.example.demo.dto.VehicleRequest;
import com.example.demo.dto.VehicleResponse;
import com.example.demo.exception.ConflictException;
import com.example.demo.exception.DownstreamServiceUnavailableException;
import com.example.demo.exception.ForbiddenOperationException;
import com.example.demo.exception.ResourceNotFoundException;
import com.example.demo.model.Vehicle;

import feign.FeignException;

@Service
public class VehicleService {

	private final VehicleRepository vehicleRepository;
	private final BookClient bookClient;
	private final TripClient tripClient;

	public VehicleService(
			VehicleRepository vehicleRepository,
			BookClient bookClient,
			TripClient tripClient) {
		this.vehicleRepository = vehicleRepository;
		this.bookClient = bookClient;
		this.tripClient = tripClient;
	}

	public List<VehicleResponse> findAll() {
		return vehicleRepository.findAll().stream()
				.map(VehicleResponse::from)
				.toList();
	}

	public VehicleResponse findById(int id) {
		Vehicle vehicle = vehicleRepository.findById(id)
				.orElseThrow(() -> new ResourceNotFoundException("Vehicle #" + id + " not found."));
		return VehicleResponse.from(vehicle);
	}

	@Transactional
	public VehicleResponse create(VehicleRequest request) {
		Vehicle vehicle = new Vehicle();
		vehicle.setVehicleName(request.getVehicleName().trim());
		vehicle.setModel(request.getModel().trim());
		vehicle.setType(request.getType().trim());
		vehicle.setDailyFee(request.getDailyFee().setScale(2, RoundingMode.HALF_UP));
		return VehicleResponse.from(vehicleRepository.save(vehicle));
	}

	@Transactional
	public VehicleResponse update(int id, VehicleRequest request) {
		Vehicle existing = vehicleRepository.findById(id)
				.orElseThrow(() -> new ResourceNotFoundException("Vehicle #" + id + " not found."));
		existing.setVehicleName(request.getVehicleName().trim());
		existing.setModel(request.getModel().trim());
		existing.setType(request.getType().trim());
		existing.setDailyFee(request.getDailyFee().setScale(2, RoundingMode.HALF_UP));
		return VehicleResponse.from(vehicleRepository.save(existing));
	}

	@Transactional
	public void delete(int id) {
		if (!vehicleRepository.existsById(id)) {
			throw new ResourceNotFoundException("Vehicle #" + id + " not found.");
		}
		boolean hasBookings;
		boolean hasTrips;
		try {
			hasBookings = bookClient.existsByVehicleid(id);
			hasTrips = tripClient.existsByVehicleid(id);
		} catch (FeignException.Forbidden | FeignException.Unauthorized ex) {
			throw new ForbiddenOperationException("You do not have permission to verify dependent records.");
		} catch (FeignException | DownstreamServiceUnavailableException ex) {
			throw new ConflictException(
					"Unable to verify dependent bookings or trips; vehicle deletion blocked.");
		}

		if (hasBookings || hasTrips) {
			throw new ConflictException(
					"Cannot delete vehicle #" + id + " because bookings or trips depend on it.");
		}
		vehicleRepository.deleteById(id);
	}
}