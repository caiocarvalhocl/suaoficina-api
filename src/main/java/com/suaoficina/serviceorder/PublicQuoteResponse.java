package com.suaoficina.serviceorder;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@JsonInclude(JsonInclude.Include.ALWAYS)
public record PublicQuoteResponse(String workshopName, Long orderNumber, String clientFirstName,
                                  VehicleSummary vehicle, List<Item> items, BigDecimal discount,
                                  BigDecimal total, LocalDateTime expiresAt, ServiceOrderDecisionType decision, boolean addendum) {
    public static PublicQuoteResponse fromOrder(ServiceOrder order, String workshopName, LocalDateTime expiresAt) {
        var vehicle = order.getVehicle();
        return new PublicQuoteResponse(workshopName, order.getId(), order.getClient().getName().strip().split("\\s+", 2)[0],
                new VehicleSummary(vehicle.getBrand(), vehicle.getModel(), vehicle.getLicensePlate()),
                order.getItems().stream().map(item -> new Item(item.getType(), item.getDescription(), item.getQuantity(),
                        item.getUnitPrice(), item.getTotalPrice(), item.isPendingApproval())).toList(),
                order.getDiscountAmount(), order.getTotalAmount(), expiresAt, null, order.canDecideAddendum());
    }

    public PublicQuoteResponse withDecision(ServiceOrderDecisionType value) {
        return new PublicQuoteResponse(workshopName, orderNumber, clientFirstName, vehicle, items, discount,
                total, expiresAt, value, addendum);
    }

    public record VehicleSummary(String brand, String model, String plate) {
    }

    public record Item(ServiceOrderItemType type, String description, Integer quantity,
                       BigDecimal unitPrice, BigDecimal totalPrice, boolean pendingApproval) {
    }
}
