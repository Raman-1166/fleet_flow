package com.example.demo.config;

import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import feign.RequestInterceptor;
import feign.RequestTemplate;

@Component
public class FeignAuthConfig implements RequestInterceptor {

	@Override
	public void apply(RequestTemplate template) {
		if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
			String authHeader = attrs.getRequest().getHeader(HttpHeaders.AUTHORIZATION);
			if (authHeader != null && !authHeader.isBlank()) {
				template.header(HttpHeaders.AUTHORIZATION, authHeader);
			}
		}
		String requestId = MDC.get(RequestCorrelationFilter.MDC_KEY);
		if (requestId != null && !requestId.isBlank()) {
			template.header(RequestCorrelationFilter.HEADER_NAME, requestId);
		}
	}
}
