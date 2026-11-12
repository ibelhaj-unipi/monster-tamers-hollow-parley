package it.unipi.monstertamers.collectionservice.api;

import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
public class ApiErrorWriter {
	private static final Pattern SAFE_CORRELATION_ID = Pattern.compile("[A-Za-z0-9._:-]{1,128}");

	public ApiError error(HttpServletRequest request, String code, String message, boolean retryable) {
		String candidate = request.getHeader("X-Correlation-ID");
		String correlationId = candidate != null && SAFE_CORRELATION_ID.matcher(candidate).matches()
				? candidate : UUID.randomUUID().toString();
		return new ApiError(code, message, retryable, correlationId);
	}

	public void write(HttpServletRequest request, HttpServletResponse response, HttpStatus status,
			String code, String message) throws IOException {
		ApiError error = error(request, code, message, false);
		response.setStatus(status.value());
		response.setContentType("application/json");
		response.setCharacterEncoding("UTF-8");
		response.setHeader("X-Correlation-ID", error.correlationId());
		response.getWriter().write("{\"code\":\"" + error.code() + "\",\"message\":\"" + error.message()
				+ "\",\"retryable\":false,\"correlationId\":\"" + error.correlationId() + "\"}");
	}
}
