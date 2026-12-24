package com.suaoficina.dashboard;

import com.suaoficina.IntegrationTest;
import com.suaoficina.client.Client;
import com.suaoficina.product.Product;
import com.suaoficina.serviceorder.ServiceOrder;
import com.suaoficina.serviceorder.ServiceOrderStatus;
import com.suaoficina.user.Role;
import com.suaoficina.vehicle.Vehicle;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import java.math.BigDecimal;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class DashboardIntegrationTest extends IntegrationTest {

    @ParameterizedTest
    @EnumSource(Role.class)
    void summaryRespectsRoleAndUsesLightweightCards(Role role) throws Exception {
        var user = createUser("viewer@test.com", role);
        var other = createUser("other@test.com", Role.MECANICO);
        var client = clientRepository.save(Client.builder().name("Client").build());
        var vehicle = vehicleRepository.save(Vehicle.builder().client(client).brand("Honda").model("CG")
                .licensePlate("ABC1234").build());
        serviceOrderRepository.save(ServiceOrder.builder().client(client).vehicle(vehicle).user(admin)
                .responsible(user).status(ServiceOrderStatus.OPEN).totalAmount(BigDecimal.TEN).build());
        serviceOrderRepository.save(ServiceOrder.builder().client(client).vehicle(vehicle).user(admin)
                .responsible(other).status(ServiceOrderStatus.OPEN).totalAmount(BigDecimal.ONE).build());
        productRepository.save(Product.builder().name("Low stock").salePrice(BigDecimal.TEN)
                .costPrice(BigDecimal.ONE).stockQuantity(1).minimumStock(2).build());

        var result = mockMvc.perform(get("/dashboard/summary").header("Authorization", bearer(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pendingCounts.QUOTE").value(0))
                .andExpect(jsonPath("$.pendingCounts.OPEN").value(role == Role.MECANICO ? 1 : 2))
                .andExpect(jsonPath("$.agenda.deliveriesToday").value(0))
                .andExpect(jsonPath("$.agenda.overdueCount").value(0))
                .andExpect(jsonPath("$.agenda.unscheduledCount").value(role == Role.MECANICO ? 1 : 2))
                .andExpect(jsonPath("$.recentOrders.length()").value(role == Role.MECANICO ? 1 : 2))
                .andExpect(jsonPath("$.recentOrders[0].items").doesNotExist())
                .andExpect(jsonPath("$.recentOrders[0].costAmount").doesNotExist())
                .andExpect(jsonPath("$.lowStockCount").value(1))
                .andExpect(jsonPath("$.lowStockProducts[0].costPrice").doesNotExist());

        if (role == Role.ADMIN) {
            result.andExpect(jsonPath("$.revenue.totalRevenue").value(0))
                    .andExpect(jsonPath("$.payables.overdueCount").value(0))
                    .andExpect(jsonPath("$.payables.overdueTotal").value(0))
                    .andExpect(jsonPath("$.payables.dueNext7DaysTotal").value(0))
                    .andExpect(jsonPath("$.reversals.totalElements").value(0));
        } else {
            result.andExpect(jsonPath("$.revenue").doesNotExist())
                    .andExpect(jsonPath("$.payables").doesNotExist())
                    .andExpect(jsonPath("$.reversals").doesNotExist());
        }
        if (role == Role.MECANICO) {
            result.andExpect(jsonPath("$.clients").doesNotExist())
                    .andExpect(jsonPath("$.vehicles").doesNotExist())
                    .andExpect(jsonPath("$.cancellations").doesNotExist());
        } else {
            result.andExpect(jsonPath("$.clients").value(1))
                    .andExpect(jsonPath("$.vehicles").value(1))
                    .andExpect(jsonPath("$.cancellations.totalElements").value(0));
        }
    }

    @Test
    void rejectsUnauthenticatedRequest() throws Exception {
        mockMvc.perform(get("/dashboard/summary")).andExpect(status().isUnauthorized());
    }
}
