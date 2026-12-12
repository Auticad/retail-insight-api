package io.github.auticad.retailapi.ai;

public class QuotaExceededException extends RuntimeException {

    private final int limit;

    public QuotaExceededException(String message, int limit) {
        super(message);
        this.limit = limit;
    }

    public int limit() {
        return limit;
    }
}
