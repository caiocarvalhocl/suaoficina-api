package com.suaoficina.report;

import org.springframework.data.domain.Page;
import java.math.BigDecimal;
import java.util.List;

public record DelinquencyResponse(List<DelinquencyRow> content, int number, int size,
        long totalElements, int totalPages, BigDecimal totalBalance, long clientCount) {

    public static DelinquencyResponse of(Page<DelinquencyRow> page, BigDecimal totalBalance, long clientCount) {
        return new DelinquencyResponse(page.getContent(), page.getNumber(), page.getSize(),
                page.getTotalElements(), page.getTotalPages(), totalBalance, clientCount);
    }
}
