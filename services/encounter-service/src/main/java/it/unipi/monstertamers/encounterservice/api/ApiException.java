package it.unipi.monstertamers.encounterservice.api;

/** Public error contract: {code,message,retryable,correlationId} with an HTTP status. */
public class ApiException extends RuntimeException {

	private static final long serialVersionUID = 1L;

	private final int status;
	private final String code;
	private final boolean retryable;

	public ApiException(int status, String code, boolean retryable) {
		super(code);
		this.status = status;
		this.code = code;
		this.retryable = retryable;
	}

	public int status() {
		return status;
	}

	public String code() {
		return code;
	}

	public boolean retryable() {
		return retryable;
	}

	public static ApiException invalid() {
		return new ApiException(400, "INVALID_REQUEST", false);
	}

	public static ApiException notFound() {
		return new ApiException(404, "RESOURCE_NOT_FOUND", false);
	}

	public static ApiException dependency() {
		return new ApiException(503, "DEPENDENCY_UNAVAILABLE", true);
	}

}
