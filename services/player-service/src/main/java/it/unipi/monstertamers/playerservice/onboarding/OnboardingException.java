package it.unipi.monstertamers.playerservice.onboarding;

public final class OnboardingException extends RuntimeException {
    private final int status;
    private final String code;
    private final boolean retryable;
    public OnboardingException(int status, String code, boolean retryable) {
        super(code); this.status = status; this.code = code; this.retryable = retryable;
    }
    public int status() { return status; }
    public String code() { return code; }
    public boolean retryable() { return retryable; }
    public static OnboardingException unavailable() { return new OnboardingException(503, "DEPENDENCY_UNAVAILABLE", true); }
}
