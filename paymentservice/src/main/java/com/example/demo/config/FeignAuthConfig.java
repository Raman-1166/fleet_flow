package com.example.demo.config;

import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import com.example.demo.security.JwtVerifierService;
import com.example.demo.security.WebhookFeignAuthScope;

import feign.RequestInterceptor;
import feign.RequestTemplate;

@Component
public class FeignAuthConfig implements RequestInterceptor {

	private static final String BOOK_SERVICE_NAME = "book-service";

	private final JwtVerifierService jwtVerifierService;

	public FeignAuthConfig(JwtVerifierService jwtVerifierService) {
		this.jwtVerifierService = jwtVerifierService;
	}

	@Override
	public void apply(RequestTemplate template) {
		String authHeader = null;
		if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
			authHeader = attrs.getRequest().getHeader(HttpHeaders.AUTHORIZATION);
		}
		if (authHeader != null && !authHeader.isBlank()) {
			template.header(HttpHeaders.AUTHORIZATION, authHeader);
		} else if (isAllowedVerifiedWebhookBookingLookup(template, WebhookFeignAuthScope.current())) {
			WebhookFeignAuthScope.LookupContext scope = WebhookFeignAuthScope.current();
			template.header(HttpHeaders.AUTHORIZATION,
					"Bearer " + jwtVerifierService.createWebhookBookingReadToken(scope.customerId()));
		}
		String requestId = MDC.get(RequestCorrelationFilter.MDC_KEY);
		if (requestId != null && !requestId.isBlank()) {
			template.header(RequestCorrelationFilter.HEADER_NAME, requestId);
		}
	}

	private boolean isAllowedVerifiedWebhookBookingLookup(
			RequestTemplate template,
			WebhookFeignAuthScope.LookupContext scope) {
		if (scope == null || template == null || template.feignTarget() == null) {
			return false;
		}
		if (!BOOK_SERVICE_NAME.equalsIgnoreCase(template.feignTarget().name())) {
			return false;
		}
		if (!"GET".equalsIgnoreCase(template.method())) {
			return false;
		}
		String expectedPath = "/books/" + scope.bookingId();
		return expectedPath.equals(template.path());
	}
}
