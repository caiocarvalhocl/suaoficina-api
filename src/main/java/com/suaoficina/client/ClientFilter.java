package com.suaoficina.client;

import java.time.LocalDate;

public record ClientFilter(String search, Boolean active, LocalDate createdFrom, LocalDate createdTo) {
}
