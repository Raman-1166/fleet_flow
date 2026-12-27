package com.example.demo.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "vehicle_booking_lock")
public class VehicleBookingLock {

	@Id
	@Column(name = "vehicle_id")
	private int vehicleId;

	@Column(name = "lock_version", nullable = false)
	private int lockVersion = 0;

	public VehicleBookingLock() {
	}

	public VehicleBookingLock(int vehicleId) {
		this.vehicleId = vehicleId;
	}

	public int getVehicleId() {
		return vehicleId;
	}

	public void setVehicleId(int vehicleId) {
		this.vehicleId = vehicleId;
	}

	public int getLockVersion() {
		return lockVersion;
	}

	public void setLockVersion(int lockVersion) {
		this.lockVersion = lockVersion;
	}
}