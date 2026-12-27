package com.example.demo.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.demo.client.DriverClient;
import com.example.demo.client.FeedbackClient;
import com.example.demo.client.VehicleClient;
import com.example.demo.dao.TripRepository;
import com.example.demo.dto.CreateTripRequest;
import com.example.demo.dto.TripResponse;
import com.example.demo.dto.UpdateTripRequest;
import com.example.demo.exception.ConflictException;
import com.example.demo.exception.DownstreamServiceUnavailableException;
import com.example.demo.exception.ForbiddenOperationException;
import com.example.demo.exception.ResourceNotFoundException;
import com.example.demo.model.Trip;

import feign.FeignException;

@Service
public class TripService {

	private final TripRepository tripRepository;
	private final DriverClient driverClient;
	private final VehicleClient vehicleClient;
	private final FeedbackClient feedbackClient;

	public TripService(
			TripRepository tripRepository,
			DriverClient driverClient,
			VehicleClient vehicleClient,
			FeedbackClient feedbackClient) {
		this.tripRepository = tripRepository;
		this.driverClient = driverClient;
		this.vehicleClient = vehicleClient;
		this.feedbackClient = feedbackClient;
	}

	public List<TripResponse> findAll() {
		return tripRepository.findAll().stream()
				.map(TripResponse::from)
				.toList();
	}

	public TripResponse findById(int id) {
		Trip trip = tripRepository.findById(id)
				.orElseThrow(() -> new ResourceNotFoundException("Trip #" + id + " not found."));
		return TripResponse.from(trip);
	}

	@Transactional
	public TripResponse create(int driverid, int vehicleid, CreateTripRequest request) {
		verifyDriverExists(driverid);
		verifyVehicleExists(vehicleid);

		Trip trip = new Trip();
		trip.setDriverid(driverid);
		trip.setVehicleid(vehicleid);
		trip.setTitle(request.getTitle().trim());
		trip.setRouteDetails(request.getRouteDetails().trim());
		// Keep the exact due date supplied by the user.
		trip.setDuedate(request.getDuedate());

		return TripResponse.from(tripRepository.save(trip));
	}

	@Transactional
	public TripResponse update(int id, UpdateTripRequest request) {
		Trip existing = tripRepository.findById(id)
				.orElseThrow(() -> new ResourceNotFoundException("Trip #" + id + " not found."));

		existing.setTitle(request.getTitle().trim());
		existing.setRouteDetails(request.getRouteDetails().trim());
		if (request.getDuedate() != null) {
			existing.setDuedate(request.getDuedate());
		}

		return TripResponse.from(tripRepository.save(existing));
	}

	@Transactional
	public void delete(int id) {
		if (!tripRepository.existsById(id)) {
			throw new ResourceNotFoundException("Trip #" + id + " not found.");
		}
		boolean hasFeedback;
		try {
			hasFeedback = feedbackClient.existsByTripid(id);
		} catch (FeignException.Forbidden | FeignException.Unauthorized ex) {
			throw new ForbiddenOperationException("You do not have permission to verify dependent feedback.");
		} catch (FeignException | DownstreamServiceUnavailableException ex) {
			throw new ConflictException("Unable to verify dependent feedback; trip deletion blocked.");
		}
		if (hasFeedback) {
			throw new ConflictException(
					"Cannot delete trip #" + id + " because feedback records depend on it.");
		}
		tripRepository.deleteById(id);
	}

	public boolean existsByVehicleOrDriver(Integer vehicleid, Integer driverid) {
		if (vehicleid != null && tripRepository.existsByVehicleid(vehicleid)) {
			return true;
		}
		return driverid != null && tripRepository.existsByDriverid(driverid);
	}

	private void verifyDriverExists(int driverid) {
		try {
			if (driverClient.findById(driverid) == null) {
				throw new ResourceNotFoundException("Driver #" + driverid + " not found.");
			}
		} catch (FeignException.NotFound ex) {
			throw new ResourceNotFoundException("Driver #" + driverid + " not found.");
		} catch (FeignException.Forbidden | FeignException.Unauthorized ex) {
			throw new ForbiddenOperationException("You do not have permission to access driver #" + driverid + ".");
		}
	}

	private void verifyVehicleExists(int vehicleid) {
		try {
			if (vehicleClient.findById(vehicleid) == null) {
				throw new ResourceNotFoundException("Vehicle #" + vehicleid + " not found.");
			}
		} catch (FeignException.NotFound ex) {
			throw new ResourceNotFoundException("Vehicle #" + vehicleid + " not found.");
		} catch (FeignException.Forbidden | FeignException.Unauthorized ex) {
			throw new ForbiddenOperationException("You do not have permission to access vehicle #" + vehicleid + ".");
		}
	}
}