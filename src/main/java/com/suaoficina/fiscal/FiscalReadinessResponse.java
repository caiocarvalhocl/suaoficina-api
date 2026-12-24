package com.suaoficina.fiscal;

import java.util.List;

public record FiscalReadinessResponse(Workshop workshop, Records products, Records clients) {

    public record Workshop(boolean ready, List<String> missing) {
    }

    public record Records(long total, long ready, List<MissingRecord> missing) {
    }

    public record MissingRecord(Long id, String name, List<String> fields) {
    }
}
