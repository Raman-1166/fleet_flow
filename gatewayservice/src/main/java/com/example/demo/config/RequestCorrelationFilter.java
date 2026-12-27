package com.example.demo.config;

import java.io.IOException;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Assigns or propagates X-Request-Id across requests, binds it into SLF4J MDC,
 * and logs concise non-actuator HTTP access timings without exposing secrets.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 2)
public class RequestCorrelationFilter extends OncePerRequestFilter {

	public static final String HEADER_NAME = "X-Request-Id";
	public static final String MDC_KEY = "requestId";
	private static final Pattern SAFE_ID_PATTERN = Pattern.compile("^[A-Za-z0-9._-]{1,64}$");
	private static final Logger log = LoggerFactory.getLogger(RequestCorrelationFilter.class);

	@Override
	protected void doFilterInternal(
			HttpServletRequest request,
			HttpServletResponse response,
			FilterChain filterChain) throws ServletException, IOException {
		String incoming = request.getHeader(HEADER_NAME);
		String requestId = (incoming != null && SAFE_ID_PATTERN.matcher(incoming.trim()).matches())
				? incoming.trim()
				: UUID.randomUUID().toString();

		MDC.put(MDC_KEY, requestId);
		response.setHeader(HEADER_NAME, requestId);

		HttpServletRequest wrappedRequest = (incoming != null && incoming.trim().equals(requestId))
				? request
				: wrapWithRequestId(request, requestId);

		long startNanos = System.nanoTime();
		try {
			filterChain.doFilter(wrappedRequest, response);
		} finally {
			String uri = request.getRequestURI();
			if (uri != null && !uri.startsWith("/actuator")) {
				long durationMs = (System.nanoTime() - startNanos) / 1_000_000L;
				log.info("HTTP {} {} -> {} ({} ms)", request.getMethod(), uri, response.getStatus(), durationMs);
			}
			MDC.remove(MDC_KEY);
		}
	}

	private HttpServletRequest wrapWithRequestId(HttpServletRequest request, String requestId) {
		return new HttpServletRequestWrapper(request) {
			@Override
			public String getHeader(String name) {
				if (HEADER_NAME.equalsIgnoreCase(name)) {
					return requestId;
				}
				return super.getHeader(name);
			}

			@Override
			public Enumeration<String> getHeaders(String name) {
				if (HEADER_NAME.equalsIgnoreCase(name)) {
					return Collections.enumeration(List.of(requestId));
				}
				return super.getHeaders(name);
			}

			@Override
			public Enumeration<String> getHeaderNames() {
				Set<String> names = new LinkedHashSet<>(Collections.list(super.getHeaderNames()));
				names.add(HEADER_NAME);
				return Collections.enumeration(names);
			}
		};
	}
}
