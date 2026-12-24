package com.suaoficina.vehicle;

import com.suaoficina.IntegrationTest;
import com.suaoficina.client.Client;
import com.suaoficina.serviceorder.ServiceOrder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class VehicleIntegrationTest extends IntegrationTest {

    private Client client;

    @BeforeEach
    void setUp() {
        client = clientRepository.save(Client.builder().name("Cliente").build());
    }

    @Nested
    @DisplayName("POST /vehicles")
    class Create {

        @Test
        @DisplayName("deve salvar a placa sem hífen e em maiúsculas")
        void shouldStorePlateWithoutHyphen() throws Exception {
            createVehicle("abc-1234")
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.licensePlate").value("ABC1234"));
        }

        @ParameterizedTest
        @CsvSource({ "ABC-1234, ABC1234", "ABC1234, ABC-1234", "ABC1234, abc-1234" })
        @DisplayName("não deve cadastrar a mesma placa com e sem hífen")
        void shouldRejectSamePlateOnCreate(String first, String second) throws Exception {
            createVehicle(first).andExpect(status().isCreated());

            createVehicle(second).andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("deve rejeitar criação de veículo com cliente inativo")
        void shouldRejectCreateVehicleWithInactiveClient() throws Exception {
            client = clientRepository.save(Client.builder().name("Cliente").active(false).build());

            mockMvc.perform(authorized(post("/vehicles"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(vehicleJson("ABC-1234", client.getId())))
                    .andExpect(status().isBadRequest());
        }
    }

    @Nested
    @DisplayName("revision intervals")
    class RevisionIntervals {

        @Test
        @DisplayName("deve cadastrar o veículo com os intervalos de revisão e devolvê-los")
        void shouldCreateVehicleWithIntervals() throws Exception {
            mockMvc.perform(authorized(post("/vehicles"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(vehicleJsonWithIntervals("ABC-1234", "6", "5000")))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.revisionIntervalMonths").value(6))
                    .andExpect(jsonPath("$.revisionIntervalKm").value(5000));
        }

        @Test
        @DisplayName("deve cadastrar o veículo sem intervalos de revisão")
        void shouldCreateVehicleWithoutIntervals() throws Exception {
            createVehicle("ABC-1234")
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.revisionIntervalMonths").doesNotExist())
                    .andExpect(jsonPath("$.revisionIntervalKm").doesNotExist());
        }

        @Test
        @DisplayName("deve alterar e limpar os intervalos pela edição do veículo")
        void shouldChangeAndClearIntervalsOnUpdate() throws Exception {
            Vehicle vehicle = saveVehicle("ABC1234", "CG 160");

            mockMvc.perform(authorized(put("/vehicles/" + vehicle.getId()))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(vehicleJsonWithIntervals("ABC1234", "12", "null")))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.revisionIntervalMonths").value(12))
                    .andExpect(jsonPath("$.revisionIntervalKm").doesNotExist());
            mockMvc.perform(authorized(get("/vehicles/" + vehicle.getId())))
                    .andExpect(jsonPath("$.revisionIntervalMonths").value(12));
            mockMvc.perform(authorized(put("/vehicles/" + vehicle.getId()))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(vehicleJson("ABC1234")))
                    .andExpect(jsonPath("$.revisionIntervalMonths").doesNotExist());
        }

        @ParameterizedTest
        @CsvSource({ "0, 5000", "-1, 5000", "6, 0", "6, -10" })
        @DisplayName("deve recusar intervalo zero ou negativo com mensagem em português")
        void shouldRejectNonPositiveIntervals(String months, String km) throws Exception {
            mockMvc.perform(authorized(post("/vehicles"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(vehicleJsonWithIntervals("ABC-1234", months, km)))
                    .andExpect(status().isBadRequest());
        }
    }

    @Nested
    @DisplayName("PUT /vehicles/{id}")
    class Update {

        @Test
        @DisplayName("não deve editar um veículo para a placa de outro mudando o hífen")
        void shouldRejectSamePlateOnUpdate() throws Exception {
            saveVehicle("ABC1234", "CG 160");
            Vehicle other = saveVehicle("XYZ9876", "Biz 125");

            mockMvc.perform(authorized(put("/vehicles/" + other.getId()))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(vehicleJson("ABC-1234")))
                    .andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("deve aceitar atualização do cadastro do veículo para o mesmo cliente inativo")
        void shouldAcceptUpdateVehicleWithSameInactiveClient() throws Exception {
            client = clientRepository.save(Client.builder().name("Cliente").active(false).build());
            Vehicle vehicle = saveVehicle("ABC-1234", "CG 160");

            mockMvc.perform(authorized(put("/vehicles/" + vehicle.getId()))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(vehicleJson("ABC-1234", client.getId())))
                    .andExpect(status().isOk());
        }

        @Test
        @DisplayName("deve rejeitar a transferência do cadastro do veículo para outro cliente inativo")
        void shouldRejectTransferVehicleForInactiveClient() throws Exception {
            Client inactiveClient = clientRepository.save(Client.builder().name("Cliente").active(false).build());
            Vehicle vehicle = saveVehicle("ABC-1234", "CG 160");

            mockMvc.perform(authorized(put("/vehicles/" + vehicle.getId()))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(vehicleJson("ABC-1234", inactiveClient.getId())))
                    .andExpect(status().isBadRequest());
        }
    }

    @Nested
    @DisplayName("GET /vehicles")
    class Search {

        @ParameterizedTest
        @ValueSource(strings = { "ABC-1234", "ABC1234", "bc-12" })
        @DisplayName("a busca de veículos deve aceitar a placa com e sem hífen")
        void shouldSearchVehiclesByPlateInBothForms(String search) throws Exception {
            saveVehicle("ABC1234", "CG 160");
            saveVehicle("XYZ9876", "Biz 125");

            mockMvc.perform(authorized(get("/vehicles").param("search", search)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content", hasSize(1)));
            mockMvc.perform(authorized(get("/vehicles").param("search", search).param("active", "true")))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content", hasSize(1)));
        }

        @Test
        @DisplayName("a busca deve manter o hífen ao procurar pelo modelo")
        void shouldKeepHyphenWhenSearchingByModel() throws Exception {
            saveVehicle("ABC1234", "MT-03");

            mockMvc.perform(authorized(get("/vehicles").param("search", "MT-03")))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content", hasSize(1)));
        }
    }

    @Nested
    @DisplayName("GET /vehicles/license-plate/{plate}")
    class FindByPlate {

        @ParameterizedTest
        @ValueSource(strings = { "ABC-1234", "ABC1234", "abc-1234" })
        @DisplayName("deve encontrar pela placa com e sem hífen")
        void shouldFindByPlateInBothForms(String plate) throws Exception {
            saveVehicle("ABC1234", "CG 160");

            mockMvc.perform(authorized(get("/vehicles/license-plate/" + plate)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.licensePlate").value("ABC1234"));
        }
    }

    @Nested
    @DisplayName("GET /vehicles/client/{clientId}")
    class FindByClient {

        @Test
        @DisplayName("deve devolver só os veículos ativos quando o parâmetro não é enviado")
        void shouldReturnOnlyActiveVehiclesByDefault() throws Exception {
            saveVehicle("ABC1234", "CG 160");
            saveInactiveVehicle("XYZ9876", "Biz 125");

            mockMvc.perform(authorized(get("/vehicles/client/" + client.getId())))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$", hasSize(1)))
                    .andExpect(jsonPath("$[0].licensePlate").value("ABC1234"))
                    .andExpect(jsonPath("$[0].active").value(true));
        }

        @Test
        @DisplayName("deve devolver veículos ativos e inativos com includeInactive=true")
        void shouldReturnActiveAndInactiveVehiclesWhenRequested() throws Exception {
            saveVehicle("ABC1234", "CG 160");
            saveInactiveVehicle("XYZ9876", "Biz 125");

            mockMvc.perform(authorized(get("/vehicles/client/" + client.getId()).param("includeInactive", "true")))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$", hasSize(2)))
                    .andExpect(jsonPath("$[?(@.licensePlate == 'ABC1234')].active").value(true))
                    .andExpect(jsonPath("$[?(@.licensePlate == 'XYZ9876')].active").value(false));
        }

        @Test
        @DisplayName("deve devolver só os veículos ativos com includeInactive=false")
        void shouldReturnOnlyActiveVehiclesWhenIncludeInactiveIsFalse() throws Exception {
            saveVehicle("ABC1234", "CG 160");
            saveInactiveVehicle("XYZ9876", "Biz 125");

            mockMvc.perform(authorized(get("/vehicles/client/" + client.getId()).param("includeInactive", "false")))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$", hasSize(1)));
        }
    }

    @Nested
    @DisplayName("GET /service-orders")
    class SearchServiceOrders {

        @ParameterizedTest
        @ValueSource(strings = { "ABC-1234", "ABC1234" })
        @DisplayName("a busca de ordens de serviço deve aceitar a placa com e sem hífen")
        void shouldSearchServiceOrdersByPlateInBothForms(String search) throws Exception {
            Vehicle vehicle = saveVehicle("ABC1234", "CG 160");
            serviceOrderRepository.save(ServiceOrder.builder()
                    .client(client)
                    .vehicle(vehicle)
                    .user(admin)
                    .build());

            mockMvc.perform(authorized(get("/service-orders").param("search", search)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content", hasSize(1)));
            mockMvc.perform(authorized(get("/service-orders").param("search", search).param("status", "QUOTE")))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content", hasSize(1)));
        }
    }

    private Vehicle saveVehicle(String plate, String model) {
        return vehicleRepository.save(Vehicle.builder()
                .client(client)
                .licensePlate(plate)
                .brand("Honda")
                .model(model)
                .build());
    }

    private Vehicle saveInactiveVehicle(String plate, String model) {
        return vehicleRepository.save(Vehicle.builder()
                .client(client)
                .licensePlate(plate)
                .brand("Honda")
                .model(model)
                .active(false)
                .build());
    }

    private ResultActions createVehicle(String plate) throws Exception {
        return mockMvc.perform(authorized(post("/vehicles"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(vehicleJson(plate)));
    }

    private String vehicleJson(String plate) {
        return vehicleJson(plate, client.getId());
    }

    private String vehicleJsonWithIntervals(String plate, String months, String km) {
        return """
                {"clientId": %d, "licensePlate": "%s", "brand": "Honda", "model": "CG 160",
                 "revisionIntervalMonths": %s, "revisionIntervalKm": %s}
                """.formatted(client.getId(), plate, months, km);
    }

    private String vehicleJson(String plate, Long clientId) {
        return """
                {"clientId": %d, "licensePlate": "%s", "brand": "Honda", "model": "CG 160"}
                """.formatted(clientId, plate);
    }
}
