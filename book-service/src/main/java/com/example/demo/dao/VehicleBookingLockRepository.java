package com.example.demo.dao;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.example.demo.model.VehicleBookingLock;

import jakarta.persistence.LockModeType;

public interface VehicleBookingLockRepository extends JpaRepository<VehicleBookingLock, Integer> {

	@Modifying
	@Query(value = "INSERT IGNORE INTO vehicle_booking_lock (vehicle_id, lock_version) VALUES (:vehicleId, 0)", nativeQuery = true)
	void insertIgnore(@Param("vehicleId") int vehicleId);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("SELECT l FROM VehicleBookingLock l WHERE l.vehicleId = :vehicleId")
	Optional<VehicleBookingLock> findByVehicleIdForUpdate(@Param("vehicleId") int vehicleId);
}