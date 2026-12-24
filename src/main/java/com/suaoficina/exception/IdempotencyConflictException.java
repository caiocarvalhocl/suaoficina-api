package com.suaoficina.exception;

public class IdempotencyConflictException extends ConflictException {
    public IdempotencyConflictException() {
        super("Chave de idempotência já usada com outros dados");
    }
}
