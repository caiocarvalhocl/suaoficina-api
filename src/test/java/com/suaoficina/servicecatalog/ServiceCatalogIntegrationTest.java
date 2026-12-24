package com.suaoficina.servicecatalog;

import com.suaoficina.IntegrationTest;
import com.suaoficina.client.Client;
import com.suaoficina.serviceorder.ServiceOrder;
import com.suaoficina.serviceorder.ServiceOrderStatus;
import com.suaoficina.user.Role;
import com.suaoficina.vehicle.Vehicle;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ServiceCatalogIntegrationTest extends IntegrationTest {

    @Test
    @DisplayName("deve restringir alterações e ocultar serviços inativos do mecânico")
    void shouldManageCatalog() throws Exception {
        var mechanic = createUser("mechanic@test.com", Role.MECANICO);
        var operator = createUser("operator@test.com", Role.OPERADOR);
        String body = "{\"name\":\"Revisão\",\"defaultPrice\":80.00}";
        String response = mockMvc.perform(post("/service-catalog").header("Authorization", bearer(operator))
                .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long id = objectMapper.readTree(response).get("id").asLong();
        mockMvc.perform(authorized(post("/service-catalog")).contentType(MediaType.APPLICATION_JSON)
                .content(body.replace("Revisão", "REVISÃO"))).andExpect(status().isBadRequest());
        mockMvc.perform(get("/service-catalog").header("Authorization", bearer(mechanic)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1));
        mockMvc.perform(put("/service-catalog/" + id).header("Authorization", bearer(mechanic))
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
        mockMvc.perform(authorized(patch("/service-catalog/" + id + "/toggle-status")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));
        mockMvc.perform(get("/service-catalog").header("Authorization", bearer(mechanic)).param("active", "false"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        mockMvc.perform(get("/service-catalog/" + id).header("Authorization", bearer(mechanic)))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("deve travar preço do mecânico e preservar snapshot de item de aditivo")
    void shouldPreserveAddendumSnapshot() throws Exception {
        var mechanic = createUser("mechanic@test.com", Role.MECANICO);
        var client = clientRepository.save(Client.builder().name("Cliente").build());
        var vehicle = vehicleRepository.save(Vehicle.builder().client(client).licensePlate("ABC1234")
                .brand("Honda").model("CG").build());
        var order = serviceOrderRepository.save(ServiceOrder.builder().client(client).vehicle(vehicle)
                .user(admin).responsible(mechanic).status(ServiceOrderStatus.IN_PROGRESS)
                .approvedAt(LocalDateTime.now()).build());
        var catalog = serviceCatalogItemRepository.save(ServiceCatalogItem.builder().name("Revisão")
                .defaultPrice(new BigDecimal("80.00")).build());
        String url = "/service-orders/" + order.getId() + "/items";
        String body = "{\"type\":\"SERVICE\",\"serviceCatalogId\":" + catalog.getId();
        mockMvc.perform(post(url).header("Authorization", bearer(mechanic)).contentType(MediaType.APPLICATION_JSON)
                .content(body + ",\"unitPrice\":79.99}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("O preço de serviços do catálogo não pode ser alterado pelo mecânico"));
        mockMvc.perform(authorized(post(url)).contentType(MediaType.APPLICATION_JSON)
                .content(body.replace("SERVICE", "PART") + "}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Serviço do catálogo só vale para itens de serviço"));
        mockMvc.perform(post(url).header("Authorization", bearer(mechanic)).contentType(MediaType.APPLICATION_JSON)
                .content(body + "}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.items[0].description").value("Revisão"))
                .andExpect(jsonPath("$.items[0].unitPrice").value(80.0))
                .andExpect(jsonPath("$.items[0].serviceCatalogId").value(catalog.getId()))
                .andExpect(jsonPath("$.items[0].pendingApproval").value(true));
        mockMvc.perform(authorized(put("/service-catalog/" + catalog.getId())).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Revisão geral\",\"defaultPrice\":100.00}"))
                .andExpect(status().isOk());
        mockMvc.perform(authorized(patch("/service-catalog/" + catalog.getId() + "/toggle-status")))
                .andExpect(status().isOk());
        mockMvc.perform(authorized(get("/service-orders/" + order.getId())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].description").value("Revisão"))
                .andExpect(jsonPath("$.items[0].unitPrice").value(80.0));
        mockMvc.perform(authorized(post(url)).contentType(MediaType.APPLICATION_JSON).content(body + "}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("Serviço do catálogo inativo"));
    }
}
