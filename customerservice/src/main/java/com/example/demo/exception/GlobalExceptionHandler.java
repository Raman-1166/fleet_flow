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

	public static class InvalidCredentialsException extends RuntimeException {
		public InvalidCredentialsException(String message) {
			super(message);
		}
	}

	public static class PasswordSetupRequiredException extends RuntimeException {
		public PasswordSetupRequiredException(String message) {
			super(message);
		}
	}

	public static class ConflictException extends RuntimeException {
		public ConflictException(String message) {
			super(message);
		}
	}

	public static class ForbiddenException extends RuntimeException {
		public ForbiddenException(String message) {
			super(message);
		}
	}

	public static class NotFoundException extends RuntimeException {
		public NotFoundException(String message) {
			super(message);
		}
	}

	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ResponseEntity<Map<String, Object>> handleValidation(MethodArgumentNotValidException ex) {
		Map<String, String> fieldErrors = new HashMap<>();
		for (FieldError err : ex.getBindingResult().getFieldErrors()) {
			fieldErrors.put(err.getField(), err.getDefaultMessage());
		}
		Map<String, Object> body = new HashMap<>();
		body.put("error", "Validation Failed");
		body.put("message", fieldErrors.values().stream().findFirst().orElse("Invalid input."));
		body.put("fieldErrors", fieldErrors);
		return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body);
	}

	@ExceptionHandler(IllegalArgumentException.class)
	public ResponseEntity<Map<String, Object>> handleIllegalArgument(IllegalArgumentException ex) {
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

	@ExceptionHandler(InvalidCredentialsException.class)
	public ResponseEntity<Map<String, Object>> handleInvalidCredentials(InvalidCredentialsException ex) {
		return buildError(HttpStatus.UNAUTHORIZED, "Unauthorized", ex.getMessage(), null);
	}

	@ExceptionHandler(PasswordSetupRequiredException.class)
	public ResponseEntity<Map<String, Object>> handlePasswordSetupRequired(PasswordSetupRequiredException ex) {
		return buildError(HttpStatus.CONFLICT, "Password Setup Required", ex.getMessage(), "PASSWORD_SETUP_REQUIRED");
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

	@ExceptionHandler({ ForbiddenException.class, AccessDeniedException.class })
	public ResponseEntity<Map<String, Object>> handleForbidden(Exception ex) {
		String message = ex instanceof ForbiddenException
				? ex.getMessage()
				: "You do not have permission to perform this action.";
		return buildError(HttpStatus.FORBIDDEN, "Forbidden", message, null);
	}

	@ExceptionHandler({ NotFoundException.class, NoResourceFoundException.class })
	public ResponseEntity<Map<String, Object>> handleNotFound(Exception ex) {
		String message = ex instanceof NotFoundException ? ex.getMessage() : "Resource not found.";
		return buildError(HttpStatus.NOT_FOUND, "Not Found", message, null);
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
	public ResponseEntity<Map<String, Object>> handleGeneric(Exception ex) {
		return buildError(HttpStatus.INTERNAL_SERVER_ERROR, "Internal Server Error",
				"An unexpected error occurred.", null);
	}

	private ResponseEntity<Map<String, Object>> buildError(
			HttpStatus status, String error, String message, String code) {
		Map<String, Object> body = new HashMap<>();
		body.put("error", error);
		body.put("message", message);
		if (code != null) {
			body.put("code", code);
		}
		return ResponseEntity.status(status).body(body);
	}
}
