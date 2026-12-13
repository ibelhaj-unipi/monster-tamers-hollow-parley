package it.unipi.monstertamers.collectionservice.security;

import java.io.ByteArrayInputStream;
import java.io.IOException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.web.filter.OncePerRequestFilter;

import it.unipi.monstertamers.collectionservice.api.ApiErrorWriter;

/** Bound the bytes before MVC parses JSON, including when there is no Content-Length. */
final class RequestSizeFilter extends OncePerRequestFilter {
	private static final int LIMIT = 16 * 1024;
	private final ApiErrorWriter errors;

	RequestSizeFilter(ApiErrorWriter errors) {
		this.errors = errors;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws IOException, ServletException {
		long length = request.getContentLengthLong();
		if (length > LIMIT) {
			tooLarge(request, response);
			return;
		}
		if (length == 0) {
			chain.doFilter(request, response);
			return;
		}
		byte[] body = request.getInputStream().readNBytes(LIMIT + 1);
		if (body.length > LIMIT) {
			tooLarge(request, response);
			return;
		}
		if (body.length > 0 && ("GET".equals(request.getMethod()) || "DELETE".equals(request.getMethod()))) {
			errors.write(request, response, HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "Unexpected request body.");
			return;
		}
		chain.doFilter(new HttpServletRequestWrapper(request) {
			private final ServletInputStream stream = new BodyStream(body);

			@Override
			public ServletInputStream getInputStream() { return stream; }
		}, response);
	}

	private void tooLarge(HttpServletRequest request, HttpServletResponse response) throws IOException {
		errors.write(request, response, HttpStatus.CONTENT_TOO_LARGE, "PAYLOAD_TOO_LARGE", "Request body exceeds 16 KiB.");
	}

	private static final class BodyStream extends ServletInputStream {
		private final ByteArrayInputStream input;

		BodyStream(byte[] body) { input = new ByteArrayInputStream(body); }

		@Override
		public int read() { return input.read(); }
		@Override
		public int read(byte[] buffer, int offset, int length) { return input.read(buffer, offset, length); }
		@Override
		public boolean isFinished() { return input.available() == 0; }
		@Override
		public boolean isReady() { return true; }
		@Override
		public void setReadListener(ReadListener listener) {
			throw new UnsupportedOperationException("Synchronous request bodies only");
		}
	}
}
