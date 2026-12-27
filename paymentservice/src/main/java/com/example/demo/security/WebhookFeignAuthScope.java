package com.example.demo.security;

/**
 * Thread-scoped authorization context activated strictly for the booking lookup
 * performed after a {@code payment.captured} Razorpay webhook signature is verified.
 */
public final class WebhookFeignAuthScope {

	public record LookupContext(int bookingId, int customerId) {}

	public interface Scope extends AutoCloseable {
		@Override
		void close();
	}

	private static final ThreadLocal<LookupContext> CURRENT = new ThreadLocal<>();

	private WebhookFeignAuthScope() {}

	public static Scope open(int bookingId, int customerId) {
		if (bookingId <= 0 || customerId <= 0) {
			throw new IllegalArgumentException("bookingId and customerId must be positive.");
		}
		LookupContext previous = CURRENT.get();
		CURRENT.set(new LookupContext(bookingId, customerId));
		return () -> {
			if (previous == null) {
				CURRENT.remove();
			} else {
				CURRENT.set(previous);
			}
		};
	}

	public static LookupContext current() {
		return CURRENT.get();
	}
}
