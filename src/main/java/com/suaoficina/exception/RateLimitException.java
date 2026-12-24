package com.suaoficina.exception;

import lombok.Getter;

@Getter
public class RateLimitException extends RuntimeException {
    private final long retryAfter;

    public RateLimitException(long retryAfter) {
        super("Muitas tentativas. Tente novamente em alguns minutos.");
        this.retryAfter = retryAfter;
    }
}
