package com.suaoficina.serviceorder;

import com.suaoficina.IntegrationTest;
import com.suaoficina.client.Client;
import com.suaoficina.product.Product;
import com.suaoficina.user.Role;
import com.suaoficina.user.User;
import com.suaoficina.vehicle.Vehicle;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;

import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ServiceOrderCostIntegrationTest extends IntegrationTest {

    private Client client;
    private Vehicle vehicle;
    private Product product;
    private User operator;

    @BeforeEach
    void setUp() {
        operator = createUser("operator@test.com", Role.OPERADOR);
        client = clientRepository.save(Client.builder().name("Cliente").build());
        vehicle = vehicleRepository.save(Vehicle.builder()
                .client(client)
                .licensePlate("ABC1234")
                .brand("Honda")
                .model("CG 160")
                .build());
        product = productRepository.save(Product.builder()
                .name("Óleo 10W40")
                .costPrice(new BigDecimal("20.00"))
                .salePrice(new BigDecimal("45.00"))
                .stockQuantity(50)
                .build());
    }

    @Nested
    @DisplayName("POST /service-orders/{id}/items")
    class AddItem {

        @Test
        @DisplayName("deve gravar o custo do produto no item e mostrá-lo ao administrador")
        void shouldStoreProductCostOnItem() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.OPEN);

            addPart(orderId, 2, admin)
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.items[0].unitCost").value(20.00))
                    .andExpect(jsonPath("$.items[0].totalCost").value(40.00))
                    .andExpect(jsonPath("$.items[0].costStatus").value("KNOWN"))
                    .andExpect(jsonPath("$.costAmount").value(40.00))
                    .andExpect(jsonPath("$.marginAmount").value(50.00))
                    .andExpect(jsonPath("$.unknownCostItems").value(0));
        }

        @Test
        @DisplayName("não deve alterar o custo dos itens antigos quando o custo do produto muda")
        void shouldKeepOldItemCostWhenProductCostChanges() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.OPEN);
            addPart(orderId, 1, admin).andExpect(status().isCreated());

            product.setCostPrice(new BigDecimal("35.00"));
            productRepository.save(product);
            addPart(orderId, 1, admin).andExpect(status().isCreated());

            getOrder(orderId, admin)
                    .andExpect(jsonPath("$.items[0].unitCost").value(20.00))
                    .andExpect(jsonPath("$.items[1].unitCost").value(35.00))
                    .andExpect(jsonPath("$.costAmount").value(55.00));
        }

        @Test
        @DisplayName("deve gravar o custo do produto no item também enquanto a OS é orçamento")
        void shouldStoreProductCostOnItemWhileQuote() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.QUOTE);

            addPart(orderId, 2, admin)
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.status").value("QUOTE"))
                    .andExpect(jsonPath("$.items[0].unitCost").value(20.00))
                    .andExpect(jsonPath("$.items[0].costStatus").value("KNOWN"))
                    .andExpect(jsonPath("$.costAmount").value(40.00))
                    .andExpect(jsonPath("$.marginAmount").value(50.00));
        }

        @Test
        @DisplayName("deve manter o custo gravado no orçamento quando o custo do produto muda antes da aprovação")
        void shouldKeepQuoteItemCostAfterApproval() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.QUOTE);
            addPart(orderId, 1, admin).andExpect(status().isCreated());

            product.setCostPrice(new BigDecimal("35.00"));
            productRepository.save(product);
            mockMvc.perform(post("/service-orders/" + orderId + "/approval")
                    .header("Authorization", bearer(admin)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("OPEN"))
                    .andExpect(jsonPath("$.items[0].unitCost").value(20.00))
                    .andExpect(jsonPath("$.costAmount").value(20.00));
        }

        @Test
        @DisplayName("deve registrar custo atual no item pendente")
        void shouldTakeCurrentCostForPendingItem() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.QUOTE);
            addPart(orderId, 1, admin).andExpect(status().isCreated());
            mockMvc.perform(post("/service-orders/" + orderId + "/approval")
                    .header("Authorization", bearer(admin)))
                    .andExpect(status().isOk());
            product.setCostPrice(new BigDecimal("35.00"));
            productRepository.save(product);

            addPart(orderId, 1, admin)
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.status").value("OPEN"))
                    .andExpect(jsonPath("$.items[0].unitCost").value(20.00))
                    .andExpect(jsonPath("$.items[1].unitCost").value(35.00))
                    .andExpect(jsonPath("$.costAmount").value(55.00));
        }

        @Test
        @DisplayName("deve marcar como custo desconhecido a peça de produto sem custo")
        void shouldReportUnknownCostForProductWithoutCost() throws Exception {
            product.setCostPrice(null);
            productRepository.save(product);
            Long orderId = saveOrder(ServiceOrderStatus.OPEN);

            addPart(orderId, 1, admin)
                    .andExpect(jsonPath("$.items[0].unitCost").value(nullValue()))
                    .andExpect(jsonPath("$.items[0].costStatus").value("UNKNOWN"))
                    .andExpect(jsonPath("$.unknownCostItems").value(1));
        }

        @Test
        @DisplayName("deve marcar serviço e peça sem produto como sem custo aplicável")
        void shouldReportNotApplicableForServiceAndPartWithoutProduct() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.OPEN);

            addItem(orderId, itemJson("SERVICE", null, 1, "80.00"), admin).andExpect(status().isCreated());
            addItem(orderId, itemJson("PART", null, 1, "30.00"), admin)
                    .andExpect(jsonPath("$.items[0].costStatus").value("NOT_APPLICABLE"))
                    .andExpect(jsonPath("$.items[1].costStatus").value("NOT_APPLICABLE"))
                    .andExpect(jsonPath("$.items[1].unitCost").value(nullValue()))
                    .andExpect(jsonPath("$.costAmount").value(0))
                    .andExpect(jsonPath("$.marginAmount").value(110.00));
        }

        @Test
        @DisplayName("não deve mostrar custo nem margem ao operador na resposta")
        void shouldHideCostFromOperatorInResponse() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.OPEN);

            addPart(orderId, 2, operator)
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.items[0].unitCost").value(nullValue()))
                    .andExpect(jsonPath("$.items[0].totalCost").value(nullValue()))
                    .andExpect(jsonPath("$.items[0].costStatus").value(nullValue()))
                    .andExpect(jsonPath("$.costAmount").value(nullValue()))
                    .andExpect(jsonPath("$.marginAmount").value(nullValue()))
                    .andExpect(jsonPath("$.unknownCostItems").value(nullValue()));

            getOrder(orderId, admin).andExpect(jsonPath("$.items[0].unitCost").value(20.00));
        }
    }

    @Nested
    @DisplayName("itens anteriores ao registro de custo")
    class LegacyItems {

        @Test
        @DisplayName("deve informar custo desconhecido, nunca zero, e contar o item na OS")
        void shouldReportUnknownCostForLegacyItem() throws Exception {
            Long orderId = saveOrderWithLegacyPart();

            getOrder(orderId, admin)
                    .andExpect(jsonPath("$.items[0].unitCost").value(nullValue()))
                    .andExpect(jsonPath("$.items[0].totalCost").value(nullValue()))
                    .andExpect(jsonPath("$.items[0].costStatus").value("UNKNOWN"))
                    .andExpect(jsonPath("$.costAmount").value(0))
                    .andExpect(jsonPath("$.marginAmount").value(90.00))
                    .andExpect(jsonPath("$.unknownCostItems").value(1));
        }
    }

    @Nested
    @DisplayName("visibilidade do custo")
    class Visibility {

        @Test
        @DisplayName("deve mostrar custo e margem ao administrador e ocultá-los do operador na consulta")
        void shouldShowCostOnlyToAdmin() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.OPEN);
            addPart(orderId, 1, admin).andExpect(status().isCreated());

            getOrder(orderId, admin)
                    .andExpect(jsonPath("$.marginAmount").value(25.00))
                    .andExpect(jsonPath("$.items[0].unitCost").value(20.00));
            getOrder(orderId, operator)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.marginAmount").value(nullValue()))
                    .andExpect(jsonPath("$.costAmount").value(nullValue()))
                    .andExpect(jsonPath("$.items[0].unitCost").value(nullValue()))
                    .andExpect(jsonPath("$.items[0].costStatus").value(nullValue()));
        }

        @Test
        @DisplayName("deve ocultar o custo do operador nas listagens")
        void shouldHideCostFromOperatorInLists() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.OPEN);
            addPart(orderId, 1, admin).andExpect(status().isCreated());

            mockMvc.perform(get("/service-orders").header("Authorization", bearer(operator)))
                    .andExpect(jsonPath("$.content[0].marginAmount").value(nullValue()))
                    .andExpect(jsonPath("$.content[0].items[0].unitCost").value(nullValue()));
            mockMvc.perform(get("/service-orders/vehicle/" + vehicle.getId())
                    .header("Authorization", bearer(operator)))
                    .andExpect(jsonPath("$.content[0].marginAmount").value(nullValue()))
                    .andExpect(jsonPath("$.content[0].items[0].unitCost").value(nullValue()));
            mockMvc.perform(authorized(get("/service-orders")))
                    .andExpect(jsonPath("$.content[0].marginAmount").value(25.00))
                    .andExpect(jsonPath("$.content[0].items[0].unitCost").value(20.00));
        }

        @Test
        @DisplayName("deve ocultar o custo do operador ao atualizar e ao mudar o status")
        void shouldHideCostFromOperatorOnUpdateAndStatusChange() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.IN_PROGRESS);
            addPart(orderId, 1, admin).andExpect(status().isCreated());

            mockMvc.perform(put("/service-orders/" + orderId)
                    .header("Authorization", bearer(operator))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"clientId\":" + client.getId() + ",\"vehicleId\":" + vehicle.getId()
                            + ",\"discountAmount\":5.00}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.marginAmount").value(nullValue()))
                    .andExpect(jsonPath("$.items[0].unitCost").value(nullValue()));
            mockMvc.perform(patch("/service-orders/" + orderId + "/status")
                    .header("Authorization", bearer(operator))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"status\":\"COMPLETED\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.marginAmount").value(nullValue()))
                    .andExpect(jsonPath("$.items[0].costStatus").value(nullValue()));
        }

        @Test
        @DisplayName("deve descontar o desconto da OS na margem")
        void shouldSubtractDiscountFromMargin() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.IN_PROGRESS);
            addPart(orderId, 1, admin).andExpect(status().isCreated());

            mockMvc.perform(authorized(put("/service-orders/" + orderId))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"clientId\":" + client.getId() + ",\"vehicleId\":" + vehicle.getId()
                            + ",\"discountAmount\":5.00}"))
                    .andExpect(jsonPath("$.totalAmount").value(40.00))
                    .andExpect(jsonPath("$.costAmount").value(20.00))
                    .andExpect(jsonPath("$.marginAmount").value(20.00));
        }
    }

    private Long saveOrder(ServiceOrderStatus status) {
        return serviceOrderRepository.save(ServiceOrder.builder()
                .client(client)
                .vehicle(vehicle)
                .user(admin)
                .status(status)
                .build()).getId();
    }

    private Long saveOrderWithLegacyPart() {
        ServiceOrder order = ServiceOrder.builder()
                .client(client)
                .vehicle(vehicle)
                .user(admin)
                .status(ServiceOrderStatus.COMPLETED)
                .servicesAmount(BigDecimal.ZERO)
                .partsAmount(new BigDecimal("90.00"))
                .totalAmount(new BigDecimal("90.00"))
                .build();
        order.getItems().add(ServiceOrderItem.builder()
                .serviceOrder(order)
                .type(ServiceOrderItemType.PART)
                .product(product)
                .description("Óleo 10W40")
                .quantity(2)
                .unitPrice(new BigDecimal("45.00"))
                .build());
        return serviceOrderRepository.save(order).getId();
    }

    private ResultActions addPart(Long orderId, int quantity, User user) throws Exception {
        return addItem(orderId, itemJson("PART", product.getId(), quantity, "45.00"), user);
    }

    private ResultActions addItem(Long orderId, String body, User user) throws Exception {
        return mockMvc.perform(post("/service-orders/" + orderId + "/items")
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private ResultActions getOrder(Long orderId, User user) throws Exception {
        MockHttpServletRequestBuilder request = get("/service-orders/" + orderId)
                .header("Authorization", bearer(user));
        return mockMvc.perform(request);
    }

    private String itemJson(String type, Long productId, int quantity, String unitPrice) {
        return "{\"type\":\"" + type + "\",\"productId\":" + productId + ",\"description\":\"Item\",\"quantity\":"
                + quantity + ",\"unitPrice\":" + unitPrice + "}";
    }
}
