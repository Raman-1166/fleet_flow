package com.example.demo.client;

import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

import com.example.demo.exception.DownstreamServiceUnavailableException;

import feign.FeignException;

final class FeignFallbackUtil {
	private FeignFallbackUtil() {}

	static RuntimeException translate(Throwable cause, String downstreamName) {
		Throwable cur = cause;
		while (cur != null) {
			if (cur instanceof FeignException.FeignClientException clientEx) {
				return clientEx;
			}
			cur = cur.getCause();
		}
		return new DownstreamServiceUnavailableException(
				downstreamName + " is temporarily unavailable. Please try again shortly.");
	}
}

@Component
class DriverClientFallbackFactory implements FallbackFactory<DriverClient> {
	@Override
	public DriverClient create(Throwable cause) {
		return id -> {
			throw FeignFallbackUtil.translate(cause, "Driver service");
		};
	}
}

@Component
class VehicleClientFallbackFactory implements FallbackFactory<VehicleClient> {
	@Override
	public VehicleClient create(Throwable cause) {
		return id -> {
			throw FeignFallbackUtil.translate(cause, "Vehicle service");
		};
	}
}

@Component
class FeedbackClientFallbackFactory implements FallbackFactory<FeedbackClient> {
	@Override
	public FeedbackClient create(Throwable cause) {
		return tripid -> {
			throw FeignFallbackUtil.translate(cause, "Feedback service");
		};
	}
}