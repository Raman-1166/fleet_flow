package com.example.demo.exception;

import java.util.HashMap;
import java.util.Map;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestControllerAdvice
public class GlobalExceptionHandler {

	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ResponseEntity<Map<String, Object>> handleValidation(MethodArgumentNotValidException ex) {
		Map<String, String> fieldErrors = new HashMap<>();
		for (FieldError error : ex.getBindingResult().getFieldErrors()) {
			fieldErrors.put(error.getField(), error.getDefaultMessage());
		}
		return ResponseEntity.status(HttpStatus.BAD_REQUEST)
				.body(errorBody("Validation Failed", "Input validation failed. Please check field errors.", fieldErrors));
	}

	@ExceptionHandler({
			BadRequestException.class,
			IllegalArgumentException.class,
			HttpMessageNotReadableException.class,
			MissingServletRequestParameterException.class,
			MethodArgumentTypeMismatchException.class
	})
	public ResponseEntity<Map<String, Object>> handleBadRequest(Exception ex) {
		String message = (ex instanceof BadRequestException || ex instanceof IllegalArgumentException)
				? ex.getMessage()
				: "Malformed or invalid request input.";
		return ResponseEntity.status(HttpStatus.BAD_REQUEST)
				.body(errorBody("Bad Request", message, null));
	}

	@ExceptionHandler({ ForbiddenOperationException.class, AccessDeniedException.class })
	public ResponseEntity<Map<String, Object>> handleForbidden(Exception ex) {
		String message = ex instanceof ForbiddenOperationException
				? ex.getMessage()
				: "You do not have permission to perform this action.";
		return ResponseEntity.status(HttpStatus.FORBIDDEN)
				.body(errorBody("Forbidden", message, null));
	}

	@ExceptionHandler({ ResourceNotFoundException.class, NoResourceFoundException.class })
	public ResponseEntity<Map<String, Object>> handleNotFound(Exception ex) {
		String message = ex instanceof ResourceNotFoundException ? ex.getMessage() : "Resource not found.";
		return ResponseEntity.status(HttpStatus.NOT_FOUND)
				.body(errorBody("Not Found", message, null));
	}

	@ExceptionHandler(PaymentConflictException.class)
	public ResponseEntity<Map<String, Object>> handleConflict(PaymentConflictException ex) {
		return ResponseEntity.status(HttpStatus.CONFLICT)
				.body(errorBody("Conflict", ex.getMessage(), null));
	}

	@ExceptionHandler(DataIntegrityViolationException.class)
	public ResponseEntity<Map<String, Object>> handleDataIntegrity(DataIntegrityViolationException ex) {
		return ResponseEntity.status(HttpStatus.CONFLICT)
				.body(errorBody("Conflict", "Operation conflicts with existing records or constraints.", null));
	}

	@ExceptionHandler(PaymentGatewayException.class)
	public ResponseEntity<Map<String, Object>> handleGatewayError(PaymentGatewayException ex) {
		return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
				.body(errorBody("Payment Gateway Error", ex.getMessage(), null));
	}

	@ExceptionHandler(HttpRequestMethodNotSupportedException.class)
	public ResponseEntity<Map<String, Object>> handleMethodNotSupported(HttpRequestMethodNotSupportedException ex) {
		return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
				.body(errorBody("Method Not Allowed", "HTTP method not supported for this endpoint.", null));
	}

	@ExceptionHandler(DownstreamServiceUnavailableException.class)
	public ResponseEntity<Map<String, Object>> handleServiceUnavailable(DownstreamServiceUnavailableException ex) {
		return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
				.body(errorBody("Service Unavailable", ex.getMessage(), null));
	}

	@ExceptionHandler(Exception.class)
	public ResponseEntity<Map<String, Object>> handleGeneric(Exception ex) {
		return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
				.body(errorBody("Internal Server Error", "An unexpected error occurred.", null));
	}

	private Map<String, Object> errorBody(String error, String message, Map<String, String> fieldErrors) {
		Map<String, Object> body = new HashMap<>();
		body.put("error", error);
		body.put("message", message);
		body.put("fieldErrors", fieldErrors);
		return body;
	}
}