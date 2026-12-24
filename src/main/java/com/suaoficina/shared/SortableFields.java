package com.suaoficina.shared;

import com.suaoficina.exception.InvalidSortException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.util.List;
import java.util.Set;

public final class SortableFields {

    private static final String TIEBREAKER = "id";

    private final Set<String> allowed;

    private SortableFields(Set<String> allowed) {
        this.allowed = allowed;
    }

    public static SortableFields of(String... properties) {
        return new SortableFields(Set.of(properties));
    }

    public Pageable apply(Pageable pageable) {
        if (pageable.isUnpaged() || pageable.getSort().isUnsorted()) {
            return pageable;
        }
        List<Sort.Order> orders = pageable.getSort().stream().map(this::normalized).toList();
        Sort sort = Sort.by(orders);
        if (orders.stream().noneMatch(order -> order.getProperty().equals(TIEBREAKER))) {
            sort = sort.and(Sort.by(new Sort.Order(orders.get(0).getDirection(), TIEBREAKER)));
        }
        return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), sort);
    }

    private Sort.Order normalized(Sort.Order order) {
        if (!allowed.contains(order.getProperty())) {
            throw new InvalidSortException(order.getProperty());
        }
        return new Sort.Order(order.getDirection(), order.getProperty()).nullsLast();
    }
}
