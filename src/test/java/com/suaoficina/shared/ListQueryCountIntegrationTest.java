package com.suaoficina.shared;

import com.suaoficina.IntegrationTest;
import com.suaoficina.category.Category;
import com.suaoficina.client.Client;
import com.suaoficina.product.Product;
import com.suaoficina.serviceorder.ServiceOrder;
import com.suaoficina.serviceorder.ServiceOrderCancellationRequest;
import com.suaoficina.serviceorder.ServiceOrderItem;
import com.suaoficina.serviceorder.ServiceOrderItemType;
import com.suaoficina.user.Role;
import com.suaoficina.vehicle.Vehicle;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ListQueryCountIntegrationTest extends IntegrationTest {

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    private Statistics statistics;

    @BeforeEach
    void setUp() {
        statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
    }

    @AfterEach
    void tearDown() {
        statistics.setStatisticsEnabled(false);
    }

    @ParameterizedTest
    @CsvSource({ "/service-orders", "/clients", "/categories" })
    @DisplayName("o número de consultas da listagem não deve crescer com o número de linhas")
    void shouldNotIssueQueriesPerRow(String url) throws Exception {
        saveRow(1);
        long queriesForOneRow = countQueries(url, 1);

        for (int i = 2; i <= 5; i++) {
            saveRow(i);
        }

        assertThat(countQueries(url, 5)).isEqualTo(queriesForOneRow);
    }

    private long countQueries(String url, int rows) throws Exception {
        MockHttpServletRequestBuilder request = authorized(get(url));
        statistics.clear();
        mockMvc.perform(request)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(rows));
        return statistics.getPrepareStatementCount();
    }

    private void saveRow(int number) {
        Category category = categoryRepository.save(Category.builder().name("Categoria " + number).build());
        Product product = productRepository.save(Product.builder()
                .name("Produto " + number)
                .category(category)
                .salePrice(BigDecimal.TEN)
                .build());
        Client client = clientRepository.save(Client.builder().name("Cliente " + number).build());
        Vehicle vehicle = vehicleRepository.save(Vehicle.builder()
                .client(client)
                .licensePlate("QRY000" + number)
                .brand("Honda")
                .model("CG 160")
                .build());
        ServiceOrder order = ServiceOrder.builder()
                .client(client)
                .vehicle(vehicle)
                .user(createUser("mechanic" + number + "@test.com", Role.ADMIN))
                .responsible(createUser("responsible" + number + "@test.com", Role.MECANICO))
                .build();
        order.approve(createUser("approver" + number + "@test.com", Role.OPERADOR), LocalDateTime.now());
        order.getItems().add(ServiceOrderItem.builder()
                .serviceOrder(order)
                .type(ServiceOrderItemType.PART)
                .product(product)
                .description("Peça")
                .unitPrice(BigDecimal.TEN)
                .build());
        order = serviceOrderRepository.save(order);
        cancellationRequestRepository.save(ServiceOrderCancellationRequest.builder()
                .serviceOrder(order)
                .reason("Cliente desistiu")
                .requestedBy(order.getResponsible())
                .requestedAt(LocalDateTime.now())
                .build());
    }
}
