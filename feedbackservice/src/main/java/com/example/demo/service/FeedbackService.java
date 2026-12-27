package com.example.demo.service;

import java.time.LocalDate;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.demo.client.BookingClient;
import com.example.demo.client.CustomerClient;
import com.example.demo.client.TripClient;
import com.example.demo.dao.FeedbackRepository;
import com.example.demo.dto.BookingDto;
import com.example.demo.dto.FeedbackRequest;
import com.example.demo.dto.FeedbackResponse;
import com.example.demo.exception.ForbiddenOperationException;
import com.example.demo.exception.ResourceNotFoundException;
import com.example.demo.model.Feedback;
import com.example.demo.security.AuthenticatedUser;

import feign.FeignException;

@Service
public class FeedbackService {

	private final FeedbackRepository feedbackRepository;
	private final BookingClient bookingClient;
	private final CustomerClient customerClient;
	private final TripClient tripClient;

	public FeedbackService(
			FeedbackRepository feedbackRepository,
			BookingClient bookingClient,
			CustomerClient customerClient,
			TripClient tripClient) {
		this.feedbackRepository = feedbackRepository;
		this.bookingClient = bookingClient;
		this.customerClient = customerClient;
		this.tripClient = tripClient;
	}

	public List<FeedbackResponse> findAllAuthorized(AuthenticatedUser authUser) {
		List<Feedback> items = authUser.isAdmin()
				? feedbackRepository.findAll()
				: feedbackRepository.findByCustomerid(authUser.getCustomerId());
		return items.stream().map(FeedbackResponse::from).toList();
	}

	public FeedbackResponse findByIdAuthorized(int id, AuthenticatedUser authUser) {
		Feedback feedback = findOwnedEntity(id, authUser);
		return FeedbackResponse.from(feedback);
	}

	@Transactional
	public FeedbackResponse create(
			int bookingid,
			Integer customeridParam,
			int tripid,
			FeedbackRequest request,
			AuthenticatedUser authUser) {
		int targetCustomerId = (authUser.isAdmin() && customeridParam != null)
				? customeridParam
				: authUser.getCustomerId();

		BookingDto booking = fetchBooking(bookingid);
		if (!authUser.isAdmin() && booking.getCustomerid() != targetCustomerId) {
			throw new ForbiddenOperationException("You do not have permission to review this booking.");
		}
		verifyCustomerExists(targetCustomerId);
		verifyTripExists(tripid);

		Feedback feedback = new Feedback();
		feedback.setBookingid(bookingid);
		feedback.setCustomerid(targetCustomerId);
		feedback.setTripid(tripid);
		feedback.setRatingscore(request.getRatingscore());
		feedback.setComments(request.getComments().trim());
		feedback.setFeedbackdate(LocalDate.now());
		return FeedbackResponse.from(feedbackRepository.save(feedback));
	}

	@Transactional
	public FeedbackResponse update(int id, FeedbackRequest request, AuthenticatedUser authUser) {
		Feedback existing = findOwnedEntity(id, authUser);
		existing.setRatingscore(request.getRatingscore());
		existing.setComments(request.getComments().trim());
		return FeedbackResponse.from(feedbackRepository.save(existing));
	}

	@Transactional
	public void deleteAdmin(int id) {
		if (!feedbackRepository.existsById(id)) {
			throw new ResourceNotFoundException("Feedback #" + id + " not found.");
		}
		feedbackRepository.deleteById(id);
	}

	public boolean existsByReference(Integer bookingid, Integer customerid, Integer tripid) {
		if (bookingid != null && feedbackRepository.existsByBookingid(bookingid)) {
			return true;
		}
		if (customerid != null && feedbackRepository.existsByCustomerid(customerid)) {
			return true;
		}
		return tripid != null && feedbackRepository.existsByTripid(tripid);
	}

	private Feedback findOwnedEntity(int id, AuthenticatedUser authUser) {
		Feedback feedback = feedbackRepository.findById(id)
				.orElseThrow(() -> new ResourceNotFoundException("Feedback #" + id + " not found."));
		if (!authUser.isAdmin() && feedback.getCustomerid() != authUser.getCustomerId()) {
			throw new ForbiddenOperationException("You do not have permission to access this feedback.");
		}
		return feedback;
	}

	private BookingDto fetchBooking(int bookingid) {
		BookingDto booking;
		try {
			booking = bookingClient.findById(bookingid);
		} catch (FeignException.NotFound ex) {
			throw new ResourceNotFoundException("Booking #" + bookingid + " not found.");
		} catch (FeignException.Forbidden | FeignException.Unauthorized ex) {
			throw new ForbiddenOperationException("You do not have permission to access booking #" + bookingid + ".");
		}
		if (booking == null) {
			throw new ResourceNotFoundException("Booking #" + bookingid + " not found.");
		}
		return booking;
	}

	private void verifyCustomerExists(int customerId) {
		try {
			if (customerClient.findById(customerId) == null) {
				throw new ResourceNotFoundException("Customer #" + customerId + " not found.");
			}
		} catch (FeignException.NotFound ex) {
			throw new ResourceNotFoundException("Customer #" + customerId + " not found.");
		} catch (FeignException.Forbidden | FeignException.Unauthorized ex) {
			throw new ForbiddenOperationException("You do not have permission to access customer #" + customerId + ".");
		}
	}

	private void verifyTripExists(int tripid) {
		try {
			if (tripClient.findById(tripid) == null) {
				throw new ResourceNotFoundException("Trip #" + tripid + " not found.");
			}
		} catch (FeignException.NotFound ex) {
			throw new ResourceNotFoundException("Trip #" + tripid + " not found.");
		} catch (FeignException.Forbidden | FeignException.Unauthorized ex) {
			throw new ForbiddenOperationException("You do not have permission to access trip #" + tripid + ".");
		}
	}
}