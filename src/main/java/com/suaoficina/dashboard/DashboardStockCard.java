package com.suaoficina.dashboard;

public record DashboardStockCard(Long id, String name, String barcode, String categoryName,
                                 Integer stockQuantity, Integer minimumStock, String unit) {}
