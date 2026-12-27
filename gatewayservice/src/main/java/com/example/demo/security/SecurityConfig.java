package com.example.demo.security;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletResponse;

@Configuration
public class SecurityConfig {

	private final JwtAuthenticationFilter jwtAuthenticationFilter;

	public SecurityConfig(JwtAuthenticationFilter jwtAuthenticationFilter) {
		this.jwtAuthenticationFilter = jwtAuthenticationFilter;
	}

	@Bean
	public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
		http
				.csrf(AbstractHttpConfigurer::disable)
				.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
				.exceptionHandling(ex -> ex
						.authenticationEntryPoint((req, res, authEx) -> writeError(
								res, HttpStatus.UNAUTHORIZED, "Unauthorized", "Authentication required."))
						.accessDeniedHandler((req, res, deniedEx) -> writeError(
								res, HttpStatus.FORBIDDEN, "Forbidden", "You do not have permission to perform this action.")))
				.authorizeHttpRequests(auth -> auth
						.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
						.requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
						.requestMatchers("/auth/**").permitAll()
						.requestMatchers(HttpMethod.POST, "/payments/webhook").permitAll()
						.requestMatchers("/actuator/health", "/actuator/health/**", "/actuator/info").permitAll()
						.requestMatchers("/customers/me").authenticated()
						.requestMatchers(HttpMethod.GET, "/customers").hasRole("ADMIN")
						.requestMatchers(HttpMethod.POST, "/customers").hasRole("ADMIN")
						.requestMatchers(HttpMethod.DELETE, "/customers/**").hasRole("ADMIN")
						.requestMatchers(HttpMethod.GET, "/books/exists", "/payments/exists", "/trips/exists",
								"/feedbacks/exists").hasRole("ADMIN")
						.requestMatchers(HttpMethod.POST, "/vehicles/**", "/drivers/**", "/trips/**").hasRole("ADMIN")
						.requestMatchers(HttpMethod.PUT, "/vehicles/**", "/drivers/**", "/trips/**").hasRole("ADMIN")
						.requestMatchers(HttpMethod.DELETE, "/vehicles/**", "/drivers/**", "/trips/**",
								"/books/**", "/payments/**", "/feedbacks/**").hasRole("ADMIN")
						.anyRequest().authenticated())
				.addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

		return http.build();
	}

	private void writeError(HttpServletResponse res, HttpStatus status, String error, String message)
			throws IOException {
		res.setStatus(status.value());
		res.setContentType(MediaType.APPLICATION_JSON_VALUE);
		res.setCharacterEncoding(StandardCharsets.UTF_8.name());
		res.getWriter().write(String.format("{\"error\":\"%s\",\"message\":\"%s\"}", error, message));
	}
}
