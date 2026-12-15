package it.unipi.monstertamers.encounterservice.client;

/** A failed call to Collection or Player. Status 0 means no usable HTTP answer (timeout, TLS, parse). */
public class RemoteCallException extends RuntimeException {

	private static final long serialVersionUID = 1L;

	private final int status;
	private final String code;
	private final boolean retryable;

	public RemoteCallException(int status, String code, boolean retryable) {
		super(code);
		this.status = status;
		this.code = code;
		this.retryable = retryable;
	}

	public static RemoteCallException unavailable() {
		return new RemoteCallException(0, "DEPENDENCY_UNAVAILABLE", true);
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

}
