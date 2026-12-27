package com.example.demo.clients;

import java.util.List;

import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

import com.example.demo.dto.CustomerDto;
import com.example.demo.dto.VehicleDto;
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
class CustomerClientsFallbackFactory implements FallbackFactory<CustomerClients> {
	@Override
	public CustomerClients create(Throwable cause) {
		return new CustomerClients() {
			@Override
			public CustomerDto findById(int id) {
				throw FeignFallbackUtil.translate(cause, "Customer service");
			}

			@Override
			public List<CustomerDto> findAll() {
				throw FeignFallbackUtil.translate(cause, "Customer service");
			}

			@Override
			public CustomerDto save(CustomerDto customer) {
				throw FeignFallbackUtil.translate(cause, "Customer service");
			}
		};
	}
}

@Component
class VehicleClientFallbackFactory implements FallbackFactory<VehicleClient> {
	@Override
	public VehicleClient create(Throwable cause) {
		return new VehicleClient() {
			@Override
			public VehicleDto findById(int id) {
				throw FeignFallbackUtil.translate(cause, "Vehicle service");
			}

			@Override
			public List<VehicleDto> findAll() {
				throw FeignFallbackUtil.translate(cause, "Vehicle service");
			}
		};
	}
}

@Component
class PaymentClientFallbackFactory implements FallbackFactory<PaymentClient> {
	@Override
	public PaymentClient create(Throwable cause) {
		return bookingid -> {
			throw FeignFallbackUtil.translate(cause, "Payment service");
		};
	}
}

@Component
class FeedbackClientFallbackFactory implements FallbackFactory<FeedbackClient> {
	@Override
	public FeedbackClient create(Throwable cause) {
		return bookingid -> {
			throw FeignFallbackUtil.translate(cause, "Feedback service");
		};
	}
}