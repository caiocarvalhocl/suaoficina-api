package com.suaoficina.shared;

import com.suaoficina.exception.BusinessException;

import java.time.LocalDate;
import java.time.LocalDateTime;

public record DatePeriod(LocalDateTime start, LocalDateTime endExclusive) {

    public static DatePeriod of(LocalDate from, LocalDate to, String name) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new BusinessException("A data inicial de " + name + " não pode ser posterior à data final");
        }
        return new DatePeriod(
                from == null ? null : from.atStartOfDay(),
                to == null ? null : to.plusDays(1).atStartOfDay());
    }
}
