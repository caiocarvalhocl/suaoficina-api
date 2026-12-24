package com.suaoficina.user;

import java.time.LocalDate;

public record UserFilter(String search, Boolean active, Role role, LocalDate createdFrom, LocalDate createdTo) {
}
