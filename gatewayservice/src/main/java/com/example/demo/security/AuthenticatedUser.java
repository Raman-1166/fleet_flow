package com.example.demo.security;

public class AuthenticatedUser {
	private final int customerId;
	private final String email;
	private final String role;

	public AuthenticatedUser(int customerId, String email, String role) {
		this.customerId = customerId;
		this.email = email;
		this.role = role;
	}

	public int getCustomerId() {
		return customerId;
	}

	public String getEmail() {
		return email;
	}

	public String getRole() {
		return role;
	}

	public boolean isAdmin() {
		return "ADMIN".equalsIgnoreCase(role);
	}
}
