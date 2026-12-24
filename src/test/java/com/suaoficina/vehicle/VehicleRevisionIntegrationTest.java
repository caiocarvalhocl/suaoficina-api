package com.suaoficina.vehicle;

import com.suaoficina.IntegrationTest;
import com.suaoficina.client.Client;
import com.suaoficina.serviceorder.ServiceOrder;
import com.suaoficina.serviceorder.ServiceOrderStatus;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class VehicleRevisionIntegrationTest extends IntegrationTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 6, 15);

    @TestConfiguration
    static class FixedClockConfig {

        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(TODAY.atTime(10, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
        }
    }

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    private Client client;
    private int plateCounter;

    @BeforeEach
    void setUp() {
        client = clientRepository.save(Client.builder().name("Cliente").phone("(11) 99999-0000").build());
    }

    @Nested
    @DisplayName("GET /vehicles/revision-due")
    class RevisionDue {

        @Test
        @DisplayName("deve listar o veículo cujo último atendimento atingiu o intervalo em meses")
        void shouldListVehicleWhoseMonthIntervalWasReached() throws Exception {
            Vehicle vehicle = saveVehicle(6, null, 1000);
            saveCompletedOrder(vehicle, TODAY.minusMonths(7), null);

            revisionDue()
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].vehicleId").value(vehicle.getId()))
                    .andExpect(jsonPath("$.content[0].monthsSinceLastService").value(7))
                    .andExpect(jsonPath("$.content[0].triggeredBy", hasSize(1)))
                    .andExpect(jsonPath("$.content[0].triggeredBy[0]").value("MONTHS"));
        }

        @Test
        @DisplayName("deve listar o veículo cuja quilometragem atingiu o intervalo em quilômetros")
        void shouldListVehicleWhoseKmIntervalWasReached() throws Exception {
            Vehicle vehicle = saveVehicle(12, 5000, 16000);
            saveCompletedOrder(vehicle, TODAY.minusMonths(1), 10000);

            revisionDue()
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].kmSinceLastService").value(6000))
                    .andExpect(jsonPath("$.content[0].triggeredBy", hasSize(1)))
                    .andExpect(jsonPath("$.content[0].triggeredBy[0]").value("KM"));
        }

        @Test
        @DisplayName("deve listar o veículo quando qualquer um dos dois critérios é atingido")
        void shouldListVehicleWhenEitherCriterionIsReached() throws Exception {
            Vehicle byMonths = saveVehicle(6, 5000, 10100);
            saveCompletedOrder(byMonths, TODAY.minusMonths(8), 10000);
            Vehicle byKm = saveVehicle(12, 5000, 16000);
            saveCompletedOrder(byKm, TODAY.minusMonths(2), 10000);
            Vehicle neither = saveVehicle(12, 5000, 11000);
            saveCompletedOrder(neither, TODAY.minusMonths(2), 10000);

            revisionDue()
                    .andExpect(jsonPath("$.totalElements").value(2))
                    .andExpect(jsonPath("$.content[0].vehicleId").value(byMonths.getId()))
                    .andExpect(jsonPath("$.content[0].triggeredBy[0]").value("MONTHS"))
                    .andExpect(jsonPath("$.content[1].vehicleId").value(byKm.getId()))
                    .andExpect(jsonPath("$.content[1].triggeredBy[0]").value("KM"));
        }

        @Test
        @DisplayName("deve informar os dois critérios quando ambos foram atingidos")
        void shouldReportBothCriteria() throws Exception {
            Vehicle vehicle = saveVehicle(6, 5000, 16000);
            saveCompletedOrder(vehicle, TODAY.minusMonths(9), 10000);

            revisionDue()
                    .andExpect(jsonPath("$.content[0].triggeredBy", hasSize(2)))
                    .andExpect(jsonPath("$.content[0].triggeredBy[0]").value("MONTHS"))
                    .andExpect(jsonPath("$.content[0].triggeredBy[1]").value("KM"));
        }

        @Test
        @DisplayName("deve listar quando o intervalo em meses é atingido exatamente hoje")
        void shouldListWhenMonthIntervalEqualsToday() throws Exception {
            Vehicle vehicle = saveVehicle(6, null, null);
            saveCompletedOrder(vehicle, TODAY.minusMonths(6), null);

            revisionDue()
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].monthsSinceLastService").value(6));
        }

        @Test
        @DisplayName("não deve listar quando falta um dia para o intervalo em meses")
        void shouldNotListOneDayBeforeMonthInterval() throws Exception {
            Vehicle vehicle = saveVehicle(6, null, null);
            saveCompletedOrder(vehicle, TODAY.minusMonths(6).plusDays(1), null);

            revisionDue().andExpect(jsonPath("$.totalElements").value(0));
        }

        @Test
        @DisplayName("deve listar quando a quilometragem rodada é igual ao intervalo")
        void shouldListWhenKmEqualsInterval() throws Exception {
            Vehicle vehicle = saveVehicle(null, 5000, 15000);
            saveCompletedOrder(vehicle, TODAY.minusDays(10), 10000);

            revisionDue().andExpect(jsonPath("$.totalElements").value(1));
        }

        @Test
        @DisplayName("não deve listar quando falta um quilômetro para o intervalo")
        void shouldNotListOneKmBeforeInterval() throws Exception {
            Vehicle vehicle = saveVehicle(null, 5000, 14999);
            saveCompletedOrder(vehicle, TODAY.minusDays(10), 10000);

            revisionDue().andExpect(jsonPath("$.totalElements").value(0));
        }

        @Test
        @DisplayName("não deve usar o critério de quilometragem quando a OS não tem quilometragem de entrada")
        void shouldIgnoreKmCriterionWithoutEntryMileage() throws Exception {
            Vehicle vehicle = saveVehicle(12, 5000, 90000);
            saveCompletedOrder(vehicle, TODAY.minusMonths(1), null);

            revisionDue().andExpect(jsonPath("$.totalElements").value(0));
        }

        @Test
        @DisplayName("deve listar pelos meses mesmo sem quilometragem de entrada, sem calcular os quilômetros")
        void shouldListByMonthsWithoutEntryMileage() throws Exception {
            Vehicle vehicle = saveVehicle(6, 5000, 90000);
            saveCompletedOrder(vehicle, TODAY.minusMonths(7), null);

            revisionDue()
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].lastServiceMileage").doesNotExist())
                    .andExpect(jsonPath("$.content[0].kmSinceLastService").doesNotExist())
                    .andExpect(jsonPath("$.content[0].triggeredBy", hasSize(1)));
        }

        @Test
        @DisplayName("não deve usar o critério de quilometragem quando o veículo não tem quilometragem atual")
        void shouldIgnoreKmCriterionWithoutCurrentMileage() throws Exception {
            Vehicle vehicle = saveVehicle(12, 5000, null);
            saveCompletedOrder(vehicle, TODAY.minusMonths(1), 10000);

            revisionDue().andExpect(jsonPath("$.totalElements").value(0));
        }

        @Test
        @DisplayName("deve desligar o critério cujo intervalo não foi configurado")
        void shouldDisableCriterionWithoutInterval() throws Exception {
            Vehicle onlyMonths = saveVehicle(12, null, 99000);
            saveCompletedOrder(onlyMonths, TODAY.minusMonths(2), 10000);
            Vehicle onlyKm = saveVehicle(null, 5000, 11000);
            saveCompletedOrder(onlyKm, TODAY.minusYears(3), 10000);

            revisionDue().andExpect(jsonPath("$.totalElements").value(0));
        }

        @Test
        @DisplayName("não deve listar veículo sem nenhum intervalo configurado")
        void shouldNotListVehicleWithoutIntervals() throws Exception {
            Vehicle vehicle = saveVehicle(null, null, 90000);
            saveCompletedOrder(vehicle, TODAY.minusYears(3), 10000);

            revisionDue().andExpect(jsonPath("$.totalElements").value(0));
        }

        @Test
        @DisplayName("não deve listar veículo sem nenhuma OS concluída")
        void shouldNotListVehicleWithoutCompletedOrder() throws Exception {
            saveVehicle(1, 1, 90000);
            Vehicle withOtherStatuses = saveVehicle(1, 1, 90000);
            for (ServiceOrderStatus status : new ServiceOrderStatus[] { ServiceOrderStatus.QUOTE,
                    ServiceOrderStatus.OPEN, ServiceOrderStatus.IN_PROGRESS, ServiceOrderStatus.WAITING_PARTS,
                    ServiceOrderStatus.CANCELLED, ServiceOrderStatus.REJECTED }) {
                saveOrder(withOtherStatuses, status, TODAY.minusYears(3), 1000);
            }

            revisionDue().andExpect(jsonPath("$.totalElements").value(0));
        }

        @Test
        @DisplayName("deve considerar apenas a última OS concluída do veículo")
        void shouldUseOnlyLatestCompletedOrder() throws Exception {
            Vehicle vehicle = saveVehicle(6, 5000, 12000);
            saveCompletedOrder(vehicle, TODAY.minusYears(2), 1000);
            saveCompletedOrder(vehicle, TODAY.minusMonths(1), 11000);

            revisionDue().andExpect(jsonPath("$.totalElements").value(0));

            saveOrder(vehicle, ServiceOrderStatus.CANCELLED, TODAY, 12000);
            revisionDue().andExpect(jsonPath("$.totalElements").value(0));
        }

        @Test
        @DisplayName("deve usar os dados da última OS concluída quando há mais de uma")
        void shouldReportLatestCompletedOrderData() throws Exception {
            Vehicle vehicle = saveVehicle(6, null, null);
            saveCompletedOrder(vehicle, TODAY.minusYears(2), 1000);
            Long latestId = saveCompletedOrder(vehicle, TODAY.minusMonths(8), 7000);

            revisionDue()
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].lastServiceOrderId").value(latestId))
                    .andExpect(jsonPath("$.content[0].lastServiceDate").value(TODAY.minusMonths(8).toString()))
                    .andExpect(jsonPath("$.content[0].lastServiceMileage").value(7000));
        }

        @Test
        @DisplayName("deve listar o veículo uma só vez quando duas OS foram concluídas no mesmo instante")
        void shouldListVehicleOnceWhenCompletionsTie() throws Exception {
            Vehicle vehicle = saveVehicle(6, null, null);
            saveCompletedOrder(vehicle, TODAY.minusMonths(8), 1000);
            saveCompletedOrder(vehicle, TODAY.minusMonths(8), 2000);

            revisionDue().andExpect(jsonPath("$.totalElements").value(1));
        }

        @Test
        @DisplayName("não deve listar veículo inativo")
        void shouldNotListInactiveVehicle() throws Exception {
            Vehicle vehicle = saveVehicle(6, null, null);
            saveCompletedOrder(vehicle, TODAY.minusMonths(8), null);
            vehicle.setActive(false);
            vehicleRepository.save(vehicle);

            revisionDue().andExpect(jsonPath("$.totalElements").value(0));
        }

        @Test
        @DisplayName("não deve listar veículo de cliente inativo")
        void shouldNotListVehicleOfInactiveClient() throws Exception {
            Vehicle vehicle = saveVehicle(6, null, null);
            saveCompletedOrder(vehicle, TODAY.minusMonths(8), null);
            client.setActive(false);
            clientRepository.save(client);

            revisionDue().andExpect(jsonPath("$.totalElements").value(0));
        }

        @Test
        @DisplayName("deve mostrar o cliente atual do veículo depois de uma transferência")
        void shouldShowCurrentClientAfterTransfer() throws Exception {
            Vehicle vehicle = saveVehicle(6, null, null);
            saveCompletedOrder(vehicle, TODAY.minusMonths(8), null);
            Client newOwner = clientRepository
                    .save(Client.builder().name("Novo Dono").phone("(21) 88888-1111").build());
            vehicle.setClient(newOwner);
            vehicleRepository.save(vehicle);

            revisionDue()
                    .andExpect(jsonPath("$.content[0].clientId").value(newOwner.getId()))
                    .andExpect(jsonPath("$.content[0].clientName").value("Novo Dono"))
                    .andExpect(jsonPath("$.content[0].clientPhone").value("(21) 88888-1111"));
        }

        @Test
        @DisplayName("deve devolver cliente, telefone, veículo, último atendimento, quilometragens e intervalos")
        void shouldReturnTheWholeContract() throws Exception {
            Vehicle vehicle = saveVehicle(6, 5000, 18000);
            Long orderId = saveCompletedOrder(vehicle, TODAY.minusMonths(7).minusDays(3), 10000);

            revisionDue()
                    .andExpect(jsonPath("$.content[0].clientId").value(client.getId()))
                    .andExpect(jsonPath("$.content[0].clientName").value("Cliente"))
                    .andExpect(jsonPath("$.content[0].clientPhone").value("(11) 99999-0000"))
                    .andExpect(jsonPath("$.content[0].vehicleId").value(vehicle.getId()))
                    .andExpect(jsonPath("$.content[0].licensePlate").value(vehicle.getLicensePlate()))
                    .andExpect(jsonPath("$.content[0].brand").value("Honda"))
                    .andExpect(jsonPath("$.content[0].model").value("CG 160"))
                    .andExpect(jsonPath("$.content[0].lastServiceOrderId").value(orderId))
                    .andExpect(jsonPath("$.content[0].lastServiceDate")
                            .value(TODAY.minusMonths(7).minusDays(3).toString()))
                    .andExpect(jsonPath("$.content[0].lastServiceMileage").value(10000))
                    .andExpect(jsonPath("$.content[0].currentMileage").value(18000))
                    .andExpect(jsonPath("$.content[0].revisionIntervalMonths").value(6))
                    .andExpect(jsonPath("$.content[0].revisionIntervalKm").value(5000))
                    .andExpect(jsonPath("$.content[0].monthsSinceLastService").value(7))
                    .andExpect(jsonPath("$.content[0].kmSinceLastService").value(8000));
        }

        @Test
        @DisplayName("deve ordenar pelo último atendimento mais antigo primeiro e paginar")
        void shouldOrderByOldestLastServiceAndPaginate() throws Exception {
            Vehicle newest = saveVehicle(1, null, null);
            saveCompletedOrder(newest, TODAY.minusMonths(2), null);
            Vehicle oldest = saveVehicle(1, null, null);
            saveCompletedOrder(oldest, TODAY.minusMonths(20), null);
            Vehicle middle = saveVehicle(1, null, null);
            saveCompletedOrder(middle, TODAY.minusMonths(9), null);

            revisionDue()
                    .andExpect(jsonPath("$.totalElements").value(3))
                    .andExpect(jsonPath("$.content[0].vehicleId").value(oldest.getId()))
                    .andExpect(jsonPath("$.content[1].vehicleId").value(middle.getId()))
                    .andExpect(jsonPath("$.content[2].vehicleId").value(newest.getId()));
            mockMvc.perform(authorized(get("/vehicles/revision-due")).param("size", "2").param("page", "1"))
                    .andExpect(jsonPath("$.totalElements").value(3))
                    .andExpect(jsonPath("$.totalPages").value(2))
                    .andExpect(jsonPath("$.content", hasSize(1)))
                    .andExpect(jsonPath("$.content[0].vehicleId").value(newest.getId()));
        }

        @Test
        @DisplayName("deve ignorar o parâmetro de ordenação")
        void shouldIgnoreSortParameter() throws Exception {
            Vehicle newest = saveVehicle(1, null, null);
            saveCompletedOrder(newest, TODAY.minusMonths(2), null);
            Vehicle oldest = saveVehicle(1, null, null);
            saveCompletedOrder(oldest, TODAY.minusMonths(20), null);

            mockMvc.perform(authorized(get("/vehicles/revision-due")).param("sort", "licensePlate,desc"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content[0].vehicleId").value(oldest.getId()));
        }

        @Test
        @DisplayName("não deve consultar o banco uma vez por linha")
        void shouldNotQueryPerRow() throws Exception {
            for (int i = 0; i < 5; i++) {
                Vehicle vehicle = saveVehicle(1, null, null);
                saveCompletedOrder(vehicle, TODAY.minusMonths(3), null);
            }
            Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
            statistics.setStatisticsEnabled(true);
            statistics.clear();

            revisionDue().andExpect(jsonPath("$.totalElements").value(5));

            assertThat(statistics.getPrepareStatementCount()).isLessThanOrEqualTo(2);
            statistics.setStatisticsEnabled(false);
        }

        @Test
        @DisplayName("deve exigir autenticação")
        void shouldRequireAuthentication() throws Exception {
            mockMvc.perform(get("/vehicles/revision-due")).andExpect(status().isUnauthorized());
        }
    }

    private ResultActions revisionDue() throws Exception {
        return mockMvc.perform(authorized(get("/vehicles/revision-due"))).andExpect(status().isOk());
    }

    private Vehicle saveVehicle(Integer intervalMonths, Integer intervalKm, Integer currentMileage) {
        plateCounter++;
        return vehicleRepository.save(Vehicle.builder()
                .client(client)
                .licensePlate("REV%04d".formatted(plateCounter))
                .brand("Honda")
                .model("CG 160")
                .currentMileage(currentMileage)
                .revisionIntervalMonths(intervalMonths)
                .revisionIntervalKm(intervalKm)
                .build());
    }

    private Long saveCompletedOrder(Vehicle vehicle, LocalDate completedOn, Integer entryMileage) {
        return saveOrder(vehicle, ServiceOrderStatus.COMPLETED, completedOn, entryMileage);
    }

    private Long saveOrder(Vehicle vehicle, ServiceOrderStatus status, LocalDate completedOn, Integer entryMileage) {
        return serviceOrderRepository.save(ServiceOrder.builder()
                .client(vehicle.getClient())
                .vehicle(vehicle)
                .user(admin)
                .status(status)
                .entryMileage(entryMileage)
                .completedAt(status == ServiceOrderStatus.COMPLETED ? completedOn.atTime(9, 30) : null)
                .build()).getId();
    }
}
