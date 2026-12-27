package com.example.demo.dao;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.example.demo.model.Booking;

public interface BookRepository extends JpaRepository<Booking, Integer> {
	List<Booking> findByCustomerid(int customerid);
	boolean existsByVehicleid(int vehicleid);
	boolean existsByCustomerid(int customerid);

	@Query("""
			SELECT b FROM Booking b
			WHERE b.vehicleid = :vehicleId
			  AND UPPER(COALESCE(b.status, 'BOOKED')) <> 'CANCELLED'
			""")
	List<Booking> findActiveByVehicleId(@Param("vehicleId") int vehicleId);

	List<Booking> findByStartDateIsNullOrEndDateIsNull();
}
