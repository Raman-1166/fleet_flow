package com.example.demo.config;

import java.io.IOException;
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
import jakarta.servlet.http.HttpServletResponse;

/**
 * Binds X-Request-Id into SLF4J MDC and logs concise request completion metrics.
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

		long startNanos = System.nanoTime();
		try {
			filterChain.doFilter(request, response);
		} finally {
			String uri = request.getRequestURI();
			if (uri != null && !uri.startsWith("/actuator")) {
				long durationMs = (System.nanoTime() - startNanos) / 1_000_000L;
				log.info("HTTP {} {} -> {} ({} ms)", request.getMethod(), uri, response.getStatus(), durationMs);
			}
			MDC.remove(MDC_KEY);
		}
	}
}
