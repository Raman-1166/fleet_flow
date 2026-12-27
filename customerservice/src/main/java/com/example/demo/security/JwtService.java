package com.example.demo.security;

import java.nio.charset.StandardCharsets;
import java.util.Date;

import javax.crypto.SecretKey;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.example.demo.model.Customer;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

@Service
public class JwtService {

	private final SecretKey signingKey;
	private final long expirationMs;

	public JwtService(
			@Value("${app.jwt.secret}") String secret,
			@Value("${app.jwt.expiration-ms:86400000}") long expirationMs) {
		byte[] keyBytes = secret.getBytes(StandardCharsets.UTF_8);
		if (keyBytes.length < 32) {
			throw new IllegalStateException("JWT secret must be at least 32 bytes");
		}
		this.signingKey = Keys.hmacShaKeyFor(keyBytes);
		this.expirationMs = expirationMs;
	}

	public String generateToken(Customer customer) {
		long now = System.currentTimeMillis();
		return Jwts.builder()
				.subject(customer.getEmail())
				.claim("customerId", customer.getId())
				.claim("role", customer.getRole().name())
				.issuedAt(new Date(now))
				.expiration(new Date(now + expirationMs))
				.signWith(signingKey)
				.compact();
	}

	public AuthenticatedUser parseToken(String token) {
		Claims claims = Jwts.parser()
				.verifyWith(signingKey)
				.build()
				.parseSignedClaims(token)
				.getPayload();

		Number idClaim = claims.get("customerId", Number.class);
		String role = claims.get("role", String.class);
		String email = claims.getSubject();
		if (idClaim == null || role == null || email == null) {
			throw new IllegalArgumentException("Missing required JWT claims");
		}
		return new AuthenticatedUser(idClaim.intValue(), email, role);
	}
}
