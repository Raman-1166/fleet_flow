package com.example.demo.dto;

public class AuthResponse {
	private String token;
	private String tokenType = "Bearer";
	private CustomerResponse user;

	public AuthResponse() {
	}

	public AuthResponse(String token, CustomerResponse user) {
		this.token = token;
		this.user = user;
	}

	public String getToken() {
		return token;
	}

	public void setToken(String token) {
		this.token = token;
	}

	public String getTokenType() {
		return tokenType;
	}

	public void setTokenType(String tokenType) {
		this.tokenType = tokenType;
	}

	public CustomerResponse getUser() {
		return user;
	}

	public void setUser(CustomerResponse user) {
		this.user = user;
	}
}
