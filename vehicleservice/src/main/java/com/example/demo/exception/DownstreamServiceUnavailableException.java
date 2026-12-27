package com.example.demo.exception;

public class DownstreamServiceUnavailableException extends RuntimeException {
	public DownstreamServiceUnavailableException(String message) {
		super(message);
	}
}