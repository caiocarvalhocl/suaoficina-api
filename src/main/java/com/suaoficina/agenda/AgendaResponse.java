package com.suaoficina.agenda;

import java.time.LocalDate;
import java.util.List;

public record AgendaResponse(LocalDate from, LocalDate to, List<Day> days, List<AgendaOrder> overdue,
                             long overdueTotal, long unscheduledCount) {
    public record Day(LocalDate date, List<AgendaOrder> orders) {}
}
