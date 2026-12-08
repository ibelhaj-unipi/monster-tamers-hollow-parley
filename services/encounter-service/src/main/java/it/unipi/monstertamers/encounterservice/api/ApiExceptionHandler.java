package it.unipi.monstertamers.encounterservice.api;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestControllerAdvice
public class ApiExceptionHandler {

	private static final Logger LOGGER = LoggerFactory.getLogger(ApiExceptionHandler.class);

	@ExceptionHandler(ApiException.class)
	ResponseEntity<Map<String, Object>> api(ApiException error) {
		return body(error.status(), error.code(), error.retryable());
	}

	@ExceptionHandler({ HttpMessageNotReadableException.class, MissingRequestHeaderException.class,
			MissingServletRequestParameterException.class, MethodArgumentTypeMismatchException.class,
			HttpMediaTypeNotSupportedException.class })
	ResponseEntity<Map<String, Object>> invalid(Exception error) {
		return body(400, "INVALID_REQUEST", false);
	}

	@ExceptionHandler(NoResourceFoundException.class)
	ResponseEntity<Map<String, Object>> missing(NoResourceFoundException error) {
		return body(404, "RESOURCE_NOT_FOUND", false);
	}

	@ExceptionHandler(RuntimeException.class)
	ResponseEntity<Map<String, Object>> unexpected(RuntimeException error) {
		LOGGER.error("Unexpected Encounter failure", error);
		return body(500, "INTERNAL_ERROR", false);
	}

	public static Map<String, Object> payload(String code, boolean retryable) {
		Map<String, Object> payload = new LinkedHashMap<>();
		payload.put("code", code);
		payload.put("message", code);
		payload.put("retryable", retryable);
		payload.put("correlationId", UUID.randomUUID().toString());
		return payload;
	}

	private static ResponseEntity<Map<String, Object>> body(int status, String code, boolean retryable) {
		return ResponseEntity.status(HttpStatus.valueOf(status))
			.contentType(MediaType.APPLICATION_JSON)
			.body(payload(code, retryable));
	}

}
