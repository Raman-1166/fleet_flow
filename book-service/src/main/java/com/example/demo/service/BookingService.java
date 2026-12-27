package com.example.demo.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.function.Supplier;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.example.demo.clients.CustomerClients;
import com.example.demo.clients.FeedbackClient;
import com.example.demo.clients.PaymentClient;
import com.example.demo.clients.VehicleClient;
import com.example.demo.dao.BookRepository;
import com.example.demo.dao.VehicleBookingLockRepository;
import com.example.demo.dto.BookingResponse;
import com.example.demo.dto.CreateBookingRequest;
import com.example.demo.dto.UpdateBookingRequest;
import com.example.demo.dto.VehicleDto;
import com.example.demo.exception.BookingConflictException;
import com.example.demo.exception.DownstreamServiceUnavailableException;
import com.example.demo.exception.ForbiddenOperationException;
import com.example.demo.exception.ResourceNotFoundException;
import com.example.demo.model.Booking;
import com.example.demo.security.AuthenticatedUser;

import feign.FeignException;

@Service
public class BookingService {

	private static final String CURRENCY_INR = "INR";
	private static final String STATUS_BOOKED = "BOOKED";
	private static final String STATUS_CANCELLED = "CANCELLED";

	private final BookRepository bookRepository;
	private final VehicleBookingLockRepository lockRepository;
	private final VehicleLockInitializer lockInitializer;
	private final CustomerClients customerClients;
	private final VehicleClient vehicleClient;
	private final PaymentClient paymentClient;
	private final FeedbackClient feedbackClient;
	private final BookingEventProducer bookingEventProducer;
	private final PlatformTransactionManager transactionManager;

	public BookingService(
			BookRepository bookRepository,
			VehicleBookingLockRepository lockRepository,
			VehicleLockInitializer lockInitializer,
			CustomerClients customerClients,
			VehicleClient vehicleClient,
			PaymentClient paymentClient,
			FeedbackClient feedbackClient,
			BookingEventProducer bookingEventProducer,
			PlatformTransactionManager transactionManager) {
		this.bookRepository = bookRepository;
		this.lockRepository = lockRepository;
		this.lockInitializer = lockInitializer;
		this.customerClients = customerClients;
		this.vehicleClient = vehicleClient;
		this.paymentClient = paymentClient;
		this.feedbackClient = feedbackClient;
		this.bookingEventProducer = bookingEventProducer;
		this.transactionManager = transactionManager;
	}

	public List<BookingResponse> findBookingResponses(AuthenticatedUser authUser) {
		return findBookings(authUser).stream()
				.map(BookingResponse::from)
				.toList();
	}

	public BookingResponse findResponseByIdAuthorized(int id, AuthenticatedUser authUser) {
		return BookingResponse.from(findByIdAuthorized(id, authUser));
	}

	public boolean existsByVehicleOrCustomer(Integer vehicleid, Integer customerid) {
		if (vehicleid != null && bookRepository.existsByVehicleid(vehicleid)) {
			return true;
		}
		return customerid != null && bookRepository.existsByCustomerid(customerid);
	}

	public List<Booking> findBookings(AuthenticatedUser authUser) {
		if (authUser.isAdmin()) {
			return bookRepository.findAll();
		}
		return bookRepository.findByCustomerid(authUser.getCustomerId());
	}

	public Booking findByIdAuthorized(int id, AuthenticatedUser authUser) {
		Booking booking = bookRepository.findById(id)
				.orElseThrow(() -> new ResourceNotFoundException("Booking #" + id + " not found."));
		enforceOwnerOrAdmin(booking, authUser);
		return booking;
	}

	public Booking createBooking(
			Integer vehicleidParam,
			Integer customeridParam,
			CreateBookingRequest request,
			AuthenticatedUser authUser) {
		int vehicleId = resolveVehicleId(vehicleidParam, request.getVehicleid());
		int targetCustomerId = (authUser.isAdmin() && customeridParam != null)
				? customeridParam
				: authUser.getCustomerId();

		LocalDate startDate = request.getStartDate();
		if (startDate == null) {
			throw new IllegalArgumentException("startDate is required.");
		}
		if (startDate.isBefore(LocalDate.now())) {
			throw new IllegalArgumentException("startDate cannot be in the past.");
		}
		int durationDays = request.getDurationDays();
		if (durationDays < 1) {
			throw new IllegalArgumentException("durationDays must be at least 1.");
		}

		verifyCustomerExists(targetCustomerId);
		VehicleDto vehicle = fetchValidVehicle(vehicleId);

		LocalDate endDate = startDate.plusDays(durationDays - 1L);
		BigDecimal totalAmount = calculateServerTotal(vehicle.getDailyFee(), durationDays);

		lockInitializer.ensureLockRow(vehicleId);

		Booking saved = executeWithVehicleWriteLock(() -> {
			lockRepository.findByVehicleIdForUpdate(vehicleId);
			ensureNoOverlap(vehicleId, startDate, endDate, null);

			Booking booking = new Booking();
			booking.setCustomerid(targetCustomerId);
			booking.setVehicleid(vehicleId);
			booking.setBookingDate(LocalDate.now());
			booking.setStartDate(startDate);
			booking.setEndDate(endDate);
			booking.setDurationDays(durationDays);
			booking.setStatus(STATUS_BOOKED);
			booking.setTotalAmount(totalAmount);
			booking.setCurrency(CURRENCY_INR);
			Booking persisted = bookRepository.saveAndFlush(booking);
			bookingEventProducer.enqueueBookingCreated(persisted);
			return persisted;
		});

		return saved;
	}

	public Booking updateBooking(int id, UpdateBookingRequest request, AuthenticatedUser authUser) {
		Booking existing = findByIdAuthorized(id, authUser);
		if (STATUS_CANCELLED.equalsIgnoreCase(existing.getStatus())) {
			throw new BookingConflictException("Cancelled bookings cannot be modified.");
		}

		LocalDate nextStartDate = request.getStartDate() != null
				? request.getStartDate()
				: (existing.getStartDate() != null ? existing.getStartDate() : existing.getBookingDate());
		if (request.getStartDate() != null && request.getStartDate().isBefore(LocalDate.now())) {
			throw new IllegalArgumentException("startDate cannot be in the past.");
		}
		int durationDays = request.getDurationDays() != null ? request.getDurationDays() : existing.getDurationDays();
		if (durationDays < 1) {
			throw new IllegalArgumentException("durationDays must be at least 1.");
		}

		int vehicleId = existing.getVehicleid();
		VehicleDto vehicle = fetchValidVehicle(vehicleId);
		LocalDate nextEndDate = nextStartDate.plusDays(durationDays - 1L);
		BigDecimal recalculatedAmount = calculateServerTotal(vehicle.getDailyFee(), durationDays);

		lockInitializer.ensureLockRow(vehicleId);

		Booking updated = executeWithVehicleWriteLock(() -> {
			lockRepository.findByVehicleIdForUpdate(vehicleId);
			Booking current = bookRepository.findById(id)
					.orElseThrow(() -> new ResourceNotFoundException("Booking #" + id + " not found."));
			enforceOwnerOrAdmin(current, authUser);
			if (STATUS_CANCELLED.equalsIgnoreCase(current.getStatus())) {
				throw new BookingConflictException("Cancelled bookings cannot be modified.");
			}
			ensureNoOverlap(vehicleId, nextStartDate, nextEndDate, id);

			current.setStartDate(nextStartDate);
			current.setEndDate(nextEndDate);
			current.setDurationDays(durationDays);
			current.setTotalAmount(recalculatedAmount);
			current.setCurrency(CURRENCY_INR);
			// Server owns status and totalAmount; client-supplied overrides are ignored.
			Booking persisted = bookRepository.saveAndFlush(current);
			bookingEventProducer.enqueueBookingUpdated(persisted);
			return persisted;
		});

		return updated;
	}

	public Booking cancelBooking(int id, AuthenticatedUser authUser) {
		Booking existing = findByIdAuthorized(id, authUser);
		if (STATUS_CANCELLED.equalsIgnoreCase(existing.getStatus())) {
			return existing;
		}

		int vehicleId = existing.getVehicleid();
		lockInitializer.ensureLockRow(vehicleId);

		Booking cancelled = executeWithVehicleWriteLock(() -> {
			lockRepository.findByVehicleIdForUpdate(vehicleId);
			Booking current = bookRepository.findById(id)
					.orElseThrow(() -> new ResourceNotFoundException("Booking #" + id + " not found."));
			enforceOwnerOrAdmin(current, authUser);
			if (STATUS_CANCELLED.equalsIgnoreCase(current.getStatus())) {
				return current;
			}
			current.setStatus(STATUS_CANCELLED);
			Booking saved = bookRepository.saveAndFlush(current);
			bookingEventProducer.enqueueBookingCancelled(saved);
			return saved;
		});

		return cancelled;
	}

	@Transactional
	public void deleteBookingAdmin(int id) {
		Booking existing = bookRepository.findById(id)
				.orElseThrow(() -> new ResourceNotFoundException("Booking #" + id + " not found."));
		boolean hasPayments;
		boolean hasFeedback;
		try {
			hasPayments = paymentClient.existsByBookingid(id);
			hasFeedback = feedbackClient.existsByBookingid(id);
		} catch (FeignException.Forbidden | FeignException.Unauthorized ex) {
			throw new ForbiddenOperationException("You do not have permission to verify dependent records.");
		} catch (FeignException | DownstreamServiceUnavailableException ex) {
			throw new BookingConflictException(
					"Unable to verify dependent payments or feedback; booking deletion blocked.");
		}

		if (hasPayments || hasFeedback) {
			throw new BookingConflictException(
					"Cannot delete booking #" + id + " because payment or feedback records depend on it. Cancel the booking instead.");
		}

		bookRepository.deleteById(id);
		if (!STATUS_CANCELLED.equalsIgnoreCase(existing.getStatus())) {
			bookingEventProducer.enqueueBookingCancelled(existing);
		}
	}

	private <T> T executeWithVehicleWriteLock(Supplier<T> action) {
		TransactionTemplate template = new TransactionTemplate(transactionManager);
		template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRED);
		if (!TransactionSynchronizationManager.isActualTransactionActive()) {
			template.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
		}
		return template.execute(status -> action.get());
	}

	private void ensureNoOverlap(int vehicleId, LocalDate requestedStart, LocalDate requestedEnd, Integer excludeId) {
		List<Booking> activeBookings = bookRepository.findActiveByVehicleId(vehicleId);
		for (Booking b : activeBookings) {
			if (excludeId != null && b.getId() == excludeId) {
				continue;
			}
			LocalDate existingStart = b.getStartDate() != null ? b.getStartDate() : b.getBookingDate();
			if (existingStart == null) {
				continue;
			}
			LocalDate existingEnd = b.getEndDate() != null
					? b.getEndDate()
					: existingStart.plusDays(Math.max(1, b.getDurationDays()) - 1L);
			if (!existingStart.isAfter(requestedEnd) && !existingEnd.isBefore(requestedStart)) {
				throw new BookingConflictException(
						"Vehicle #" + vehicleId + " is already booked from " + existingStart + " to " + existingEnd + ".");
			}
		}
	}

	private BigDecimal calculateServerTotal(BigDecimal dailyFee, int durationDays) {
		return dailyFee
				.multiply(BigDecimal.valueOf(durationDays))
				.setScale(2, RoundingMode.HALF_UP);
	}

	private int resolveVehicleId(Integer vehicleidParam, Integer bodyVehicleId) {
		Integer resolved = vehicleidParam != null ? vehicleidParam : bodyVehicleId;
		if (resolved == null || resolved <= 0) {
			throw new IllegalArgumentException("vehicleid is required and must be positive.");
		}
		return resolved;
	}

	private void enforceOwnerOrAdmin(Booking booking, AuthenticatedUser authUser) {
		if (!authUser.isAdmin() && booking.getCustomerid() != authUser.getCustomerId()) {
			throw new ForbiddenOperationException("You do not have permission to access this booking.");
		}
	}

	private void verifyCustomerExists(int customerId) {
		try {
			if (customerClients.findById(customerId) == null) {
				throw new ResourceNotFoundException("Customer #" + customerId + " not found.");
			}
		} catch (FeignException.NotFound ex) {
			throw new ResourceNotFoundException("Customer #" + customerId + " not found.");
		} catch (FeignException.Forbidden ex) {
			throw new ForbiddenOperationException("Forbidden to access customer #" + customerId + ".");
		}
	}

	private VehicleDto fetchValidVehicle(int vehicleId) {
		VehicleDto vehicle;
		try {
			vehicle = vehicleClient.findById(vehicleId);
		} catch (FeignException.NotFound ex) {
			throw new ResourceNotFoundException("Vehicle #" + vehicleId + " not found.");
		}
		if (vehicle == null) {
			throw new ResourceNotFoundException("Vehicle #" + vehicleId + " not found.");
		}
		if (vehicle.getDailyFee() == null || vehicle.getDailyFee().compareTo(BigDecimal.ZERO) <= 0) {
			throw new IllegalArgumentException("Vehicle #" + vehicleId + " does not have a valid dailyFee in INR.");
		}
		return vehicle;
	}
}