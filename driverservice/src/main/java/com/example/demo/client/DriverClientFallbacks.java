package com.example.demo.client;

import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

import com.example.demo.exception.DownstreamServiceUnavailableException;

import feign.FeignException;

@Component
class TripClientFallbackFactory implements FallbackFactory<TripClient> {
	@Override
	public TripClient create(Throwable cause) {
		return driverid -> {
			Throwable cur = cause;
			while (cur != null) {
				if (cur instanceof FeignException.FeignClientException clientEx) {
					throw clientEx;
				}
				cur = cur.getCause();
			}
			throw new DownstreamServiceUnavailableException(
					"Trip service is temporarily unavailable. Please try again shortly.");
		};
	}
}