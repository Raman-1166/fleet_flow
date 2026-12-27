package com.example.demo.service;

import java.util.List;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.demo.client.BookClient;
import com.example.demo.client.FeedbackClient;
import com.example.demo.client.PaymentClient;
import com.example.demo.dao.CustomerRepository;
import com.example.demo.dto.AdminCreateCustomerRequest;
import com.example.demo.dto.CustomerResponse;
import com.example.demo.dto.UpdateProfileRequest;
import com.example.demo.exception.DownstreamServiceUnavailableException;
import com.example.demo.exception.GlobalExceptionHandler.ConflictException;
import com.example.demo.exception.GlobalExceptionHandler.ForbiddenException;
import com.example.demo.exception.GlobalExceptionHandler.NotFoundException;
import com.example.demo.model.Customer;
import com.example.demo.model.Role;
import com.example.demo.security.AuthenticatedUser;

import feign.FeignException;

@Service
public class CustomerService {

	private final CustomerRepository customerRepository;
	private final PasswordEncoder passwordEncoder;
	private final BookClient bookClient;
	private final PaymentClient paymentClient;
	private final FeedbackClient feedbackClient;

	public CustomerService(
			CustomerRepository customerRepository,
			PasswordEncoder passwordEncoder,
			BookClient bookClient,
			PaymentClient paymentClient,
			FeedbackClient feedbackClient) {
		this.customerRepository = customerRepository;
		this.passwordEncoder = passwordEncoder;
		this.bookClient = bookClient;
		this.paymentClient = paymentClient;
		this.feedbackClient = feedbackClient;
	}

	public CustomerResponse getMyProfile(AuthenticatedUser authUser) {
		Customer customer = customerRepository.findById(authUser.getCustomerId())
				.orElseThrow(() -> new NotFoundException("Customer profile not found."));
		return CustomerResponse.from(customer);
	}

	@Transactional
	public CustomerResponse updateMyProfile(AuthenticatedUser authUser, UpdateProfileRequest request) {
		return updateCustomerRecord(authUser.getCustomerId(), request);
	}

	@Transactional
	public CustomerResponse createByAdmin(AdminCreateCustomerRequest request) {
		String normalizedEmail = request.getEmail().trim().toLowerCase();
		if (customerRepository.existsByEmailIgnoreCase(normalizedEmail)) {
			throw new ConflictException("An account with this email already exists.");
		}
		Customer customer = new Customer();
		customer.setName(request.getName().trim());
		customer.setEmail(normalizedEmail);
		customer.setMobile(request.getMobile().trim());
		if (request.getPassword() != null && !request.getPassword().isBlank()) {
			customer.setPasswordHash(passwordEncoder.encode(request.getPassword()));
		}
		Role targetRole = Role.CUSTOMER;
		if (request.getRole() != null && "ADMIN".equalsIgnoreCase(request.getRole().trim())) {
			targetRole = Role.ADMIN;
		}
		customer.setRole(targetRole);
		return CustomerResponse.from(customerRepository.save(customer));
	}

	public List<CustomerResponse> findAll() {
		return customerRepository.findAll().stream()
				.map(CustomerResponse::from)
				.toList();
	}

	public CustomerResponse findByIdAuthorized(int id, AuthenticatedUser authUser) {
		enforceOwnerOrAdmin(id, authUser);
		Customer customer = customerRepository.findById(id)
				.orElseThrow(() -> new NotFoundException("Customer not found."));
		return CustomerResponse.from(customer);
	}

	@Transactional
	public CustomerResponse updateAuthorized(int id, UpdateProfileRequest request, AuthenticatedUser authUser) {
		enforceOwnerOrAdmin(id, authUser);
		return updateCustomerRecord(id, request);
	}

	@Transactional
	public void deleteByAdmin(int id, AuthenticatedUser authUser) {
		if (authUser != null && authUser.getCustomerId() == id) {
			throw new ConflictException("Cannot delete your own active account.");
		}
		if (!customerRepository.existsById(id)) {
			throw new NotFoundException("Customer not found.");
		}

		boolean hasBookings;
		boolean hasPayments;
		boolean hasFeedbacks;
		try {
			hasBookings = bookClient.existsByCustomerid(id);
			hasPayments = paymentClient.existsByCustomerid(id);
			hasFeedbacks = feedbackClient.existsByCustomerid(id);
		} catch (FeignException.Forbidden | FeignException.Unauthorized ex) {
			throw new ForbiddenException("You do not have permission to verify dependent customer records.");
		} catch (FeignException | DownstreamServiceUnavailableException ex) {
			throw new ConflictException(
					"Unable to verify dependent bookings, payments, or feedback; customer deletion blocked.");
		}

		if (hasBookings || hasPayments || hasFeedbacks) {
			throw new ConflictException(
					"Cannot delete customer #" + id + " because bookings, payments, or feedback depend on this customer.");
		}
		customerRepository.deleteById(id);
	}

	private void enforceOwnerOrAdmin(int targetCustomerId, AuthenticatedUser authUser) {
		if (!authUser.isAdmin() && authUser.getCustomerId() != targetCustomerId) {
			throw new ForbiddenException("You can only access your own profile.");
		}
	}

	private CustomerResponse updateCustomerRecord(int id, UpdateProfileRequest request) {
		Customer existing = customerRepository.findById(id)
				.orElseThrow(() -> new NotFoundException("Customer not found."));

		String normalizedEmail = request.getEmail().trim().toLowerCase();
		customerRepository.findFirstByEmailIgnoreCase(normalizedEmail)
				.filter(other -> other.getId() != id)
				.ifPresent(other -> {
					throw new ConflictException("Another customer is already using this email address.");
				});

		existing.setName(request.getName().trim());
		existing.setEmail(normalizedEmail);
		existing.setMobile(request.getMobile().trim());
		Customer saved = customerRepository.save(existing);
		return CustomerResponse.from(saved);
	}
}