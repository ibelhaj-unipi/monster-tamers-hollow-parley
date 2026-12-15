package it.unipi.monstertamers.collectionservice.api;

import java.beans.PropertyEditorSupport;
import java.util.UUID;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.InitBinder;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import org.springframework.web.servlet.NoHandlerFoundException;

@RestControllerAdvice
public class ApiExceptionHandler {
	private final ApiErrorWriter errors;

	public ApiExceptionHandler(ApiErrorWriter errors) { this.errors = errors; }

	@InitBinder
	void requireCanonicalIds(WebDataBinder binder) {
		binder.registerCustomEditor(UUID.class, new PropertyEditorSupport() {
			@Override
			public void setAsText(String text) { setValue(InputPolicy.uuid(text)); }
		});
	}

	@ExceptionHandler(ResponseStatusException.class)
	ResponseEntity<ApiError> responseStatus(ResponseStatusException exception, HttpServletRequest request) {
		HttpStatus status = HttpStatus.valueOf(exception.getStatusCode().value());
		String code = status == HttpStatus.UNAUTHORIZED ? "UNAUTHENTICATED"
				: status == HttpStatus.FORBIDDEN ? "FORBIDDEN"
				: status == HttpStatus.NOT_FOUND ? "RESOURCE_NOT_FOUND"
				: status == HttpStatus.CONFLICT ? "KEY_CONFLICT"
				: status == HttpStatus.SERVICE_UNAVAILABLE ? "DEPENDENCY_UNAVAILABLE" : "INVALID_REQUEST";
		return response(request, status, code);
	}

	@ExceptionHandler(OptimisticLockingFailureException.class)
	ResponseEntity<ApiError> optimisticConflict(OptimisticLockingFailureException exception,
			HttpServletRequest request) {
		return response(request, HttpStatus.CONFLICT, "KEY_CONFLICT");
	}

	@ExceptionHandler({MethodArgumentNotValidException.class, HandlerMethodValidationException.class,
			MethodArgumentTypeMismatchException.class, IllegalArgumentException.class,
			ConstraintViolationException.class, MissingServletRequestParameterException.class,
			HttpMessageNotReadableException.class})
	ResponseEntity<ApiError> invalidInput(Exception exception, HttpServletRequest request) {
		return response(request, HttpStatus.BAD_REQUEST, "INVALID_REQUEST");
	}

	@ExceptionHandler({NoResourceFoundException.class, NoHandlerFoundException.class})
	ResponseEntity<ApiError> notFound(Exception exception, HttpServletRequest request) {
		return response(request, HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND");
	}

	private ResponseEntity<ApiError> response(HttpServletRequest request, HttpStatus status, String code) {
		return ResponseEntity.status(status).body(errors.error(request, code, messageFor(code),
				status == HttpStatus.SERVICE_UNAVAILABLE));
	}

	private static String messageFor(String code) {
		return switch (code) {
			case "UNAUTHENTICATED" -> "Authentication required.";
			case "FORBIDDEN" -> "This operation is not available.";
			case "RESOURCE_NOT_FOUND" -> "The requested resource was not found.";
			case "KEY_CONFLICT" -> "The request conflicts with existing state.";
			case "DEPENDENCY_UNAVAILABLE" -> "A required service is unavailable.";
			default -> "The request is invalid.";
		};
	}
}
