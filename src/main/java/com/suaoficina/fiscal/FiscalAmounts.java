package com.suaoficina.fiscal;

import com.suaoficina.serviceorder.*;
import com.suaoficina.sale.Sale;
import com.suaoficina.product.Product;
import java.math.*;
import java.util.*;

record FiscalAmounts(List<Line> lines, BigDecimal gross, BigDecimal discount) {
    record Item(Product product, String description, Integer quantity, BigDecimal unitPrice, BigDecimal totalPrice) {
        static Item from(ServiceOrderItem item) {
            return new Item(item.getProduct(), item.getDescription(), item.getQuantity(), item.getUnitPrice(), item.getTotalPrice());
        }
    }

    record Line(Item item, BigDecimal discount) {
    }

    BigDecimal total() {
        return gross.subtract(discount);
    }

    static FiscalAmounts of(ServiceOrder order, ServiceOrderItemType type) {
        List<ServiceOrderItem> items = order.getItems().stream().filter(item -> item.getType() == type)
                .sorted(Comparator.comparing(ServiceOrderItem::getId)).toList();
        BigDecimal gross = sum(items);
        BigDecimal all = sum(order.getItems());
        BigDecimal orderDiscount = Objects.requireNonNullElse(order.getDiscountAmount(), BigDecimal.ZERO);
        BigDecimal partDiscount = all.signum() == 0 ? BigDecimal.ZERO : orderDiscount.multiply(
                sum(order.getItems().stream().filter(item -> item.getType() == ServiceOrderItemType.PART).toList()))
                .divide(all, 2, RoundingMode.HALF_UP);
        BigDecimal discount = type == ServiceOrderItemType.PART ? partDiscount : orderDiscount.subtract(partDiscount);
        return allocate(items.stream().map(Item::from).toList(), gross, discount);
    }

    static FiscalAmounts of(Sale sale) {
        return allocate(sale.getItems().stream().map(item -> new Item(item.getProduct(), item.getDescription(),
                item.getQuantity(), item.getUnitPrice(), item.getLineTotal())).toList(),
                sale.getSubtotalAmount(), sale.getDiscountAmount());
    }

    private static FiscalAmounts allocate(List<Item> items, BigDecimal gross, BigDecimal discount) {
        BigDecimal remaining = discount;
        BigDecimal remainingGross = gross;
        List<Line> lines = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            Item item = items.get(i);
            BigDecimal value = item.totalPrice();
            remainingGross = remainingGross.subtract(value);
            BigDecimal share = i == items.size() - 1 ? remaining :
                    gross.signum() == 0 ? BigDecimal.ZERO :
                            discount.multiply(value).divide(gross, 2, RoundingMode.HALF_UP);
            share = share.min(value).min(remaining).max(remaining.subtract(remainingGross));
            lines.add(new Line(item, share));
            remaining = remaining.subtract(share);
        }
        return new FiscalAmounts(lines, gross, discount);
    }

    private static BigDecimal sum(List<ServiceOrderItem> items) {
        return items.stream().map(ServiceOrderItem::getTotalPrice).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
