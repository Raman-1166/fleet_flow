package com.example.demo.service;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.demo.dao.CustomerRepository;
import com.example.demo.dto.AuthResponse;
import com.example.demo.dto.CustomerResponse;
import com.example.demo.dto.LoginRequest;
import com.example.demo.dto.RegisterRequest;
import com.example.demo.dto.SetPasswordRequest;
import com.example.demo.exception.GlobalExceptionHandler.ConflictException;
import com.example.demo.exception.GlobalExceptionHandler.InvalidCredentialsException;
import com.example.demo.exception.GlobalExceptionHandler.PasswordSetupRequiredException;
import com.example.demo.model.Customer;
import com.example.demo.model.Role;
import com.example.demo.security.JwtService;

@Service
public class AuthService {

	private final CustomerRepository customerRepository;
	private final PasswordEncoder passwordEncoder;
	private final JwtService jwtService;

	public AuthService(
			CustomerRepository customerRepository,
			PasswordEncoder passwordEncoder,
			JwtService jwtService) {
		this.customerRepository = customerRepository;
		this.passwordEncoder = passwordEncoder;
		this.jwtService = jwtService;
	}

	@Transactional
	public AuthResponse register(RegisterRequest request) {
		String normalizedEmail = request.getEmail().trim().toLowerCase();
		if (customerRepository.existsByEmailIgnoreCase(normalizedEmail)) {
			throw new ConflictException("An account with this email already exists.");
		}

		Customer customer = new Customer();
		customer.setName(request.getName().trim());
		customer.setEmail(normalizedEmail);
		customer.setMobile(request.getMobile().trim());
		customer.setPasswordHash(passwordEncoder.encode(request.getPassword()));
		customer.setRole(Role.CUSTOMER);

		Customer saved = customerRepository.save(customer);
		String token = jwtService.generateToken(saved);
		return new AuthResponse(token, CustomerResponse.from(saved));
	}

	@Transactional(readOnly = true)
	public AuthResponse login(LoginRequest request) {
		String normalizedEmail = request.getEmail().trim().toLowerCase();
		Customer customer = customerRepository.findFirstByEmailIgnoreCase(normalizedEmail)
				.orElseThrow(() -> new InvalidCredentialsException("Invalid email or password."));

		if (customer.getPasswordHash() == null || customer.getPasswordHash().isBlank()) {
			throw new PasswordSetupRequiredException(
					"Your account does not have a password yet. Set a password using your registered email and mobile number.");
		}

		if (!passwordEncoder.matches(request.getPassword(), customer.getPasswordHash())) {
			throw new InvalidCredentialsException("Invalid email or password.");
		}

		String token = jwtService.generateToken(customer);
		return new AuthResponse(token, CustomerResponse.from(customer));
	}

	@Transactional
	public AuthResponse setPassword(SetPasswordRequest request) {
		String normalizedEmail = request.getEmail().trim().toLowerCase();
		String normalizedMobile = request.getMobile().trim();

		Customer customer = customerRepository.findFirstByEmailIgnoreCase(normalizedEmail)
				.orElseThrow(() -> new InvalidCredentialsException("Invalid email or mobile number."));

		if (customer.getMobile() == null || !customer.getMobile().trim().equals(normalizedMobile)) {
			throw new InvalidCredentialsException("Invalid email or mobile number.");
		}

		if (customer.getPasswordHash() != null && !customer.getPasswordHash().isBlank()) {
			throw new ConflictException("A password is already set for this account. Please sign in normally.");
		}

		customer.setPasswordHash(passwordEncoder.encode(request.getNewPassword()));
		if (customer.getRole() == null) {
			customer.setRole(Role.CUSTOMER);
		}
		Customer saved = customerRepository.save(customer);
		String token = jwtService.generateToken(saved);
		return new AuthResponse(token, CustomerResponse.from(saved));
	}
}
