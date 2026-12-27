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
		for (FieldError err : ex.getBindingResult().getFieldErrors()) {
			fieldErrors.put(err.getField(), err.getDefaultMessage());
		}
		return buildError(HttpStatus.BAD_REQUEST, "Validation Failed",
				fieldErrors.values().stream().findFirst().orElse("Input validation failed."), fieldErrors);
	}

	@ExceptionHandler({ BadRequestException.class, IllegalArgumentException.class })
	public ResponseEntity<Map<String, Object>> handleBadRequest(RuntimeException ex) {
		return buildError(HttpStatus.BAD_REQUEST, "Bad Request", ex.getMessage(), null);
	}

	@ExceptionHandler({
			HttpMessageNotReadableException.class,
			MissingServletRequestParameterException.class,
			MethodArgumentTypeMismatchException.class
	})
	public ResponseEntity<Map<String, Object>> handleMalformedInput(Exception ex) {
		return buildError(HttpStatus.BAD_REQUEST, "Bad Request", "Malformed or invalid request input.", null);
	}

	@ExceptionHandler({ ForbiddenOperationException.class, AccessDeniedException.class })
	public ResponseEntity<Map<String, Object>> handleForbidden(Exception ex) {
		return buildError(HttpStatus.FORBIDDEN, "Forbidden",
				"You do not have permission to perform this action.", null);
	}

	@ExceptionHandler({ ResourceNotFoundException.class, NoResourceFoundException.class })
	public ResponseEntity<Map<String, Object>> handleNotFound(Exception ex) {
		String message = ex instanceof ResourceNotFoundException ? ex.getMessage() : "Resource not found.";
		return buildError(HttpStatus.NOT_FOUND, "Not Found", message, null);
	}

	@ExceptionHandler(ConflictException.class)
	public ResponseEntity<Map<String, Object>> handleConflict(ConflictException ex) {
		return buildError(HttpStatus.CONFLICT, "Conflict", ex.getMessage(), null);
	}

	@ExceptionHandler(DataIntegrityViolationException.class)
	public ResponseEntity<Map<String, Object>> handleDataIntegrity(DataIntegrityViolationException ex) {
		return buildError(HttpStatus.CONFLICT, "Conflict",
				"Operation conflicts with existing records or constraints.", null);
	}

	@ExceptionHandler(HttpRequestMethodNotSupportedException.class)
	public ResponseEntity<Map<String, Object>> handleMethodNotSupported(HttpRequestMethodNotSupportedException ex) {
		return buildError(HttpStatus.METHOD_NOT_ALLOWED, "Method Not Allowed",
				"HTTP method not supported for this endpoint.", null);
	}

	@ExceptionHandler(DownstreamServiceUnavailableException.class)
	public ResponseEntity<Map<String, Object>> handleServiceUnavailable(DownstreamServiceUnavailableException ex) {
		return buildError(HttpStatus.SERVICE_UNAVAILABLE, "Service Unavailable", ex.getMessage(), null);
	}

	@ExceptionHandler(Exception.class)
	public ResponseEntity<Map<String, Object>> handleAll(Exception ex) {
		return buildError(HttpStatus.INTERNAL_SERVER_ERROR, "Internal Server Error",
				"An unexpected error occurred.", null);
	}

	private ResponseEntity<Map<String, Object>> buildError(
			HttpStatus status, String error, String message, Map<String, String> fieldErrors) {
		Map<String, Object> body = new HashMap<>();
		body.put("error", error);
		body.put("message", message);
		body.put("fieldErrors", fieldErrors);
		return ResponseEntity.status(status).body(body);
	}
}