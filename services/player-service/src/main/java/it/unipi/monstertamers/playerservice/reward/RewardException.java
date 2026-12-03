package it.unipi.monstertamers.playerservice.reward;

public final class RewardException extends RuntimeException {
    private final int status;
    private final String code;
    private final boolean retryable;

    public RewardException(int status, String code, boolean retryable) {
        super(code);
        this.status = status;
        this.code = code;
        this.retryable = retryable;
    }
    public int status() { return status; }
    public String code() { return code; }
    public boolean retryable() { return retryable; }
}
