package com.example.demo.security;

import java.nio.charset.StandardCharsets;
import java.util.Date;

import javax.crypto.SecretKey;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

@Service
public class JwtVerifierService {

	private final SecretKey signingKey;

	public JwtVerifierService(@Value("${app.jwt.secret}") String secret) {
		byte[] keyBytes = secret.getBytes(StandardCharsets.UTF_8);
		if (keyBytes.length < 32) {
			throw new IllegalStateException("JWT secret must be at least 32 bytes");
		}
		this.signingKey = Keys.hmacShaKeyFor(keyBytes);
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

	public String createWebhookBookingReadToken(int customerId) {
		if (customerId <= 0) {
			throw new IllegalArgumentException("customerId must be positive for scoped webhook token.");
		}
		long now = System.currentTimeMillis();
		return Jwts.builder()
				.subject("webhook-booking-lookup@internal")
				.claim("customerId", customerId)
				.claim("role", "CUSTOMER")
				.issuedAt(new Date(now))
				.expiration(new Date(now + 30_000L))
				.signWith(signingKey)
				.compact();
	}
}
