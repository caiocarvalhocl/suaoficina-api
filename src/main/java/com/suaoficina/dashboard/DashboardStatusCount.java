package com.suaoficina.dashboard;

import com.suaoficina.serviceorder.ServiceOrderStatus;

public record DashboardStatusCount(ServiceOrderStatus status, Long count) {}
