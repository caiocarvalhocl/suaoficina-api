package com.suaoficina.agenda;

import com.suaoficina.serviceorder.ServiceOrderStatus;
import java.math.BigDecimal;
import java.time.LocalDateTime;

public record AgendaOrder(Long id, ServiceOrderStatus status, LocalDateTime expectedDeliveryAt,
                          String clientName, String vehiclePlate, String vehicleModel,
                          Long responsibleId, String responsibleName, String reportedProblem,
                          BigDecimal totalAmount) {}
