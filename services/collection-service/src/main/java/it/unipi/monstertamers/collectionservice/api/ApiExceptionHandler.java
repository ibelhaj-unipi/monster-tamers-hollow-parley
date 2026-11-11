package it.unipi.monstertamers.collectionservice.api;

import java.net.URI;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;

@RestControllerAdvice
public class ApiExceptionHandler {
	@ExceptionHandler(ResponseStatusException.class)
	ProblemDetail responseStatus(ResponseStatusException exception, HttpServletRequest request) {
		return problem(HttpStatus.valueOf(exception.getStatusCode().value()), exception.getReason(), request);
	}

	@ExceptionHandler({MethodArgumentNotValidException.class, HandlerMethodValidationException.class,
			MethodArgumentTypeMismatchException.class, IllegalArgumentException.class,
			jakarta.validation.ConstraintViolationException.class})
	ProblemDetail invalidInput(Exception exception, HttpServletRequest request) {
		return problem(HttpStatus.BAD_REQUEST, "Request input is invalid", request);
	}

	private ProblemDetail problem(HttpStatus status, String detail, HttpServletRequest request) {
		ProblemDetail result = ProblemDetail.forStatusAndDetail(status, detail == null ? status.getReasonPhrase() : detail);
		result.setType(URI.create("about:blank"));
		result.setInstance(URI.create(request.getRequestURI()));
		return result;
	}
}
