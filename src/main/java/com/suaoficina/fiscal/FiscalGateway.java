package com.suaoficina.fiscal;

public interface FiscalGateway {
    String authorize(FiscalDocument document);
    String cancel(FiscalDocument document, String reason);
}
