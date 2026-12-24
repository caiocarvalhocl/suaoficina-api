package com.suaoficina.dashboard;

import com.suaoficina.serviceorder.ServiceOrderStatus;
import java.math.BigDecimal;
import java.time.LocalDateTime;

public record DashboardOrderCard(Long id, Long clientId, String clientName, Long vehicleId,
                                 String vehiclePlate, String vehicleModel, ServiceOrderStatus status,
                                 BigDecimal totalAmount, Long responsibleId, String responsibleName,
                                 LocalDateTime createdAt) {}
