package com.suaoficina.exception;

public class InvalidSortException extends RuntimeException {

    public InvalidSortException(String property) {
        super("Campo de ordenação inválido: " + property);
    }
}
