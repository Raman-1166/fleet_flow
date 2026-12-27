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
class BookClientFallbackFactory implements FallbackFactory<BookClient> {
	@Override
	public BookClient create(Throwable cause) {
		return customerid -> {
			throw FeignFallbackUtil.translate(cause, "Booking service");
		};
	}
}

@Component
class PaymentClientFallbackFactory implements FallbackFactory<PaymentClient> {
	@Override
	public PaymentClient create(Throwable cause) {
		return customerid -> {
			throw FeignFallbackUtil.translate(cause, "Payment service");
		};
	}
}

@Component
class FeedbackClientFallbackFactory implements FallbackFactory<FeedbackClient> {
	@Override
	public FeedbackClient create(Throwable cause) {
		return customerid -> {
			throw FeignFallbackUtil.translate(cause, "Feedback service");
		};
	}
}