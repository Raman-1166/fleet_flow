package com.example.demo.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.example.demo.dao.VehicleBookingLockRepository;

@Service
public class VehicleLockInitializer {

	private final VehicleBookingLockRepository lockRepository;

	public VehicleLockInitializer(VehicleBookingLockRepository lockRepository) {
		this.lockRepository = lockRepository;
	}

	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public void ensureLockRow(int vehicleId) {
		lockRepository.insertIgnore(vehicleId);
	}
}