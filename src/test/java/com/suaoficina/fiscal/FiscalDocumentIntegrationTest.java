package com.suaoficina.fiscal;

import com.suaoficina.IntegrationTest;
import com.suaoficina.client.Client;
import com.suaoficina.product.Product;
import com.suaoficina.serviceorder.*;
import com.suaoficina.shared.TestDocuments;
import com.suaoficina.user.Role;
import com.suaoficina.vehicle.Vehicle;
import com.suaoficina.workshop.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.w3c.dom.Document;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Import(FiscalDocumentIntegrationTest.FiscalClockConfiguration.class)
class FiscalDocumentIntegrationTest extends IntegrationTest {
    @TestConfiguration
    static class FiscalClockConfiguration {
        @Bean
        @Primary
        Clock fiscalClock() {
            return Clock.system(ZoneId.of("America/Manaus"));
        }
    }

    @Autowired
    private Clock clock;

    @Autowired
    private WorkshopSettingsRepository workshops;

    @Autowired
    private FiscalDocumentService service;

    private Client client;
    private Product product;
    private Vehicle vehicle;

    @BeforeEach
    void fiscalSetup() {
        workshops.save(WorkshopSettings.builder().id(1L).name("Oficina & Filhos").legalName("Oficina Ltda")
                .document(TestDocuments.CNPJ).stateRegistration("123456789").municipalRegistration("123")
                .taxRegime(TaxRegime.SIMPLES_NACIONAL).cnae("4541206").serviceCode("14.01")
                .issRate(new BigDecimal("5")).street("Rua A").number("1").district("Centro")
                .city("Porto Alegre").cityCode("4314902").state("RS").zipCode("90000000").defaultCfop("5102").build());
        client = clientRepository.save(Client.builder().name("Cliente & Filho").documentNumber(TestDocuments.CPF)
                .icmsTaxpayerIndicator(IcmsTaxpayerIndicator.NAO_CONTRIBUINTE).street("Rua B").number("2")
                .district("Centro").city("Porto Alegre").cityCode("4314902").state("RS").zipCode("90000000").build());
        vehicle = vehicleRepository.save(Vehicle.builder().client(client).licensePlate("ABC1234").brand("Honda").model("CG").build());
        product = productRepository.save(Product.builder().name("Filtro").salePrice(new BigDecimal("10")).ncm("84212300")
                .origin(0).icmsCode("102").pisCst("04").cofinsCst("99").commercialUnit("UN").build());
    }

    @AfterEach
    void cleanWorkshop() {
        workshops.deleteAll();
    }

    private ServiceOrder order(ServiceOrderStatus status, ServiceOrderItemType type, Product itemProduct) {
        ServiceOrder order = ServiceOrder.builder().client(client).vehicle(vehicle).user(admin).status(status)
                .discountAmount(new BigDecimal("1.00")).totalAmount(new BigDecimal("19.00")).build();
        for (int i = 0; i < 2; i++) {
            order.getItems().add(ServiceOrderItem.builder().serviceOrder(order).type(type).product(itemProduct)
                    .description("Peça & <óleo> \"especial\"").quantity(1).unitPrice(BigDecimal.TEN).build());
        }
        return serviceOrderRepository.saveAndFlush(order);
    }

    private long issue(Long orderId, String type) throws Exception {
        String response = mockMvc.perform(authorized(post("/service-orders/{id}/fiscal-documents", orderId))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"" + type + "\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.environment").value("SIMULACAO"))
                .andExpect(jsonPath("$.status").value("AUTHORIZED_SIMULATED")).andExpect(jsonPath("$.xml").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("id").asLong();
    }

    @Test
    void issuesDownloadsCancelsAndReissuesNfe() throws Exception {
        var order = order(ServiceOrderStatus.COMPLETED, ServiceOrderItemType.PART, product);
        LocalDateTime beforeIssue = LocalDateTime.now(clock).withNano(0);
        long id = issue(order.getId(), "NFE");
        assertThat(fiscalDocuments.findById(id).orElseThrow().getIssuedAt())
                .isBetween(beforeIssue, LocalDateTime.now(clock));
        mockMvc.perform(authorized(get("/fiscal-documents/{id}", id)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.orderId").value(order.getId()))
                .andExpect(jsonPath("$.xml").doesNotExist()).andExpect(jsonPath("$.cancellationXml").doesNotExist());
        byte[] bytes = mockMvc.perform(authorized(get("/fiscal-documents/{id}/xml", id)))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andReturn().getResponse().getContentAsByteArray();
        Document xml = parse(bytes);
        assertThat(xml.getElementsByTagName("dhEmi").item(0).getTextContent()).endsWith("-04:00");
        assertThat(xml.getElementsByTagName("vNF").item(0).getTextContent()).isEqualTo("19.00");
        assertThat(xml.getElementsByTagName("CFOP").item(0).getTextContent()).isEqualTo("5102");
        assertThat(xml.getElementsByTagName("xProd").item(1).getTextContent()).isEqualTo("Peça & <óleo> \"especial\"");
        assertThat(xml.getElementsByTagName("xNome").item(1).getTextContent()).contains("SEM VALOR FISCAL");
        assertThat(xml.getElementsByTagName("tPag").item(0).getTextContent()).isEqualTo("90");
        assertThat(xml.getElementsByTagName("vPag").item(0).getTextContent()).isEqualTo("0.00");
        byte[] batch = mockMvc.perform(authorized(get("/fiscal-documents/{id}/xml", id).param("wrap", "batch")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        assertThat(parse(batch).getDocumentElement().getLocalName()).isEqualTo("enviNFe");
        mockMvc.perform(authorized(post("/service-orders/{id}/fiscal-documents", order.getId()))
                .contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"NFE\"}")).andExpect(status().isConflict());
        mockMvc.perform(authorized(post("/fiscal-documents/{id}/cancel", id))
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"   curto   \"}")).andExpect(status().isBadRequest());
        LocalDateTime beforeCancellation = LocalDateTime.now(clock).minusSeconds(1);
        String cancellation = "{\"reason\":\"  Cancelamento de teste fiscal  \"}";
        mockMvc.perform(authorized(post("/fiscal-documents/{id}/cancel", id))
                .contentType(MediaType.APPLICATION_JSON).content(cancellation)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED_SIMULATED"))
                .andExpect(jsonPath("$.cancelReason").value("Cancelamento de teste fiscal"));
        mockMvc.perform(authorized(post("/fiscal-documents/{id}/cancel", id))
                .contentType(MediaType.APPLICATION_JSON).content(cancellation)).andExpect(status().isConflict());
        assertThat(fiscalDocuments.findById(id).orElseThrow().getCancelledAt())
                .isBetween(beforeCancellation, LocalDateTime.now(clock).plusSeconds(1));
        assertThat(fiscalDocuments.findById(id).orElseThrow().getCancellationXml()).contains("110111");
        assertThat(mockMvc.perform(authorized(get("/fiscal-documents/{id}/xml", id)))
                .andReturn().getResponse().getContentAsByteArray()).isEqualTo(bytes);
        long second = issue(order.getId(), "NFE");
        assertThat(fiscalDocuments.findById(second).orElseThrow().getNumber()).isEqualTo(2);
        mockMvc.perform(authorized(get("/service-orders/{id}/fiscal-documents", order.getId())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));
        String date = fiscalDocuments.findById(second).orElseThrow().getIssuedAt().toLocalDate().toString();
        mockMvc.perform(authorized(get("/fiscal-documents").param("type", "NFE").param("status", "AUTHORIZED_SIMULATED")
                        .param("from", date).param("to", date).param("size", "1")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1));
        assertThat(auditEvents.findAll()).extracting(event -> event.getEvent())
                .contains("FISCAL_DOCUMENT_SIMULATED", "FISCAL_DOCUMENT_CANCELLED_SIMULATED", "FISCAL_XML_DOWNLOADED");
    }

    @Test
    void issuesNfseAndCalculatesIss() throws Exception {
        var order = order(ServiceOrderStatus.COMPLETED, ServiceOrderItemType.SERVICE, null);
        long id = issue(order.getId(), "NFSE");
        Document xml = parse(mockMvc.perform(authorized(get("/fiscal-documents/{id}/xml", id)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray());
        assertThat(xml.getDocumentElement().getNodeName()).isEqualTo("NFSeSimulada");
        assertThat(xml.getElementsByTagName("valorIss").item(0).getTextContent()).isEqualTo("0.95");
        assertThat(xml.getElementsByTagName("valorLiquido").item(0).getTextContent()).isEqualTo("19.00");
        mockMvc.perform(authorized(get("/fiscal-documents/{id}/xml", id).param("wrap", "batch")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsInvalidOrdersAndNonAdmins() throws Exception {
        var open = order(ServiceOrderStatus.OPEN, ServiceOrderItemType.PART, product);
        var free = order(ServiceOrderStatus.COMPLETED, ServiceOrderItemType.PART, null);
        var completed = order(ServiceOrderStatus.COMPLETED, ServiceOrderItemType.PART, product);
        for (var invalid : new ServiceOrder[]{open, free}) {
            mockMvc.perform(authorized(post("/service-orders/{id}/fiscal-documents", invalid.getId()))
                    .contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"NFE\"}")).andExpect(status().isBadRequest());
        }
        mockMvc.perform(authorized(post("/service-orders/{id}/fiscal-documents", completed.getId()))
                .contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"NFSE\"}")).andExpect(status().isBadRequest());
        long issued = issue(completed.getId(), "NFE");
        for (Role role : new Role[]{Role.OPERADOR, Role.MECANICO}) {
            String token = bearer(createUser(role.name() + "@fiscal.test", role));
            mockMvc.perform(get("/fiscal-documents").header("Authorization", token)).andExpect(status().isForbidden());
            mockMvc.perform(post("/service-orders/{id}/fiscal-documents", completed.getId()).header("Authorization", token)
                    .contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"NFE\"}")).andExpect(status().isForbidden());
            mockMvc.perform(get("/service-orders/{id}/fiscal-documents", completed.getId()).header("Authorization", token))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get("/fiscal-documents/{id}", issued).header("Authorization", token)).andExpect(status().isForbidden());
            mockMvc.perform(get("/fiscal-documents/{id}/xml", issued).header("Authorization", token)).andExpect(status().isForbidden());
            mockMvc.perform(post("/fiscal-documents/{id}/cancel", issued).header("Authorization", token)
                    .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Cancelamento de teste\"}"))
                    .andExpect(status().isForbidden());
        }
        var incomplete = order(ServiceOrderStatus.COMPLETED, ServiceOrderItemType.PART, product);
        client.setDocumentNumber(null);
        clientRepository.save(client);
        product.setNcm(null);
        productRepository.save(product);
        workshops.save(WorkshopSettings.builder().id(1L).name("Oficina").build());
        mockMvc.perform(authorized(post("/service-orders/{id}/fiscal-documents", incomplete.getId()))
                .contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"NFE\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.allOf(
                        org.hamcrest.Matchers.containsString("CPF ou CNPJ"), org.hamcrest.Matchers.containsString("NCM"),
                        org.hamcrest.Matchers.containsString("Inscrição estadual"))));
    }

    @Test
    void allocatesConcurrentNumbers() throws Exception {
        var first = order(ServiceOrderStatus.COMPLETED, ServiceOrderItemType.PART, product);
        var second = order(ServiceOrderStatus.COMPLETED, ServiceOrderItemType.PART, product);
        try (var executor = Executors.newFixedThreadPool(2)) {
            CountDownLatch start = new CountDownLatch(1);
            var a = executor.submit(() -> {
                start.await();
                return service.issue(first.getId(), FiscalDocumentType.NFE, admin.getId()).number();
            });
            var b = executor.submit(() -> {
                start.await();
                return service.issue(second.getId(), FiscalDocumentType.NFE, admin.getId()).number();
            });
            start.countDown();
            assertThat(java.util.List.of(a.get(15, TimeUnit.SECONDS), b.get(15, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(1L, 2L);
        }
    }

    @Test
    void allowsOneDocumentOfEachTypeOnTheSameOrder() throws Exception {
        ServiceOrder order = ServiceOrder.builder().client(client).vehicle(vehicle).user(admin)
                .status(ServiceOrderStatus.COMPLETED).discountAmount(new BigDecimal("1.00")).build();
        order.getItems().add(ServiceOrderItem.builder().serviceOrder(order).type(ServiceOrderItemType.PART)
                .product(product).description("Filtro").unitPrice(BigDecimal.TEN).build());
        order.getItems().add(ServiceOrderItem.builder().serviceOrder(order).type(ServiceOrderItemType.SERVICE)
                .description("Revisão").unitPrice(BigDecimal.TEN).build());
        order = serviceOrderRepository.saveAndFlush(order);
        long nfe = issue(order.getId(), "NFE");
        long nfse = issue(order.getId(), "NFSE");
        assertThat(fiscalDocuments.findById(nfe).orElseThrow().getTotal()).isEqualByComparingTo("9.50");
        assertThat(fiscalDocuments.findById(nfse).orElseThrow().getTotal()).isEqualByComparingTo("9.50");
        assertThat(fiscalDocuments.findById(nfe).orElseThrow().getNumber()).isEqualTo(1);
        assertThat(fiscalDocuments.findById(nfse).orElseThrow().getNumber()).isEqualTo(1);
    }

    private long createSale(Long clientId) throws Exception {
        product.setStockQuantity(20);
        productRepository.save(product);
        var body = new java.util.HashMap<String, Object>();
        if (clientId != null) {
            body.put("clientId", clientId);
        }
        body.put("discountAmount", 1);
        body.put("items", java.util.List.of(java.util.Map.of("productId", product.getId(), "quantity", 2)));
        body.put("payments", java.util.List.of(java.util.Map.of("method", "PIX", "amount", 9),
                java.util.Map.of("method", "CASH", "amount", 10)));
        String response = mockMvc.perform(authorized(post("/sales")).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("id").asLong();
    }

    @Test
    void issuesSaleNfeAndPreventsCancellationUntilDocumentIsCancelled() throws Exception {
        long saleId = createSale(client.getId());
        String response = mockMvc.perform(authorized(post("/sales/{id}/fiscal-documents", saleId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.saleId").value(saleId))
                .andExpect(jsonPath("$.orderId").doesNotExist())
                .andExpect(jsonPath("$.total").value(19))
                .andReturn().getResponse().getContentAsString();
        long id = objectMapper.readTree(response).get("id").asLong();
        mockMvc.perform(authorized(get("/sales/{id}", saleId)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.fiscalDocuments[0].id").value(id));
        mockMvc.perform(authorized(get("/fiscal-documents").param("saleId", Long.toString(saleId))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content[0].saleId").value(saleId));
        Document xml = parse(mockMvc.perform(authorized(get("/fiscal-documents/{id}/xml", id)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray());
        assertThat(xml.getElementsByTagName("qCom").item(0).getTextContent()).isEqualTo("2");
        assertThat(xml.getElementsByTagName("vDesc").item(0).getTextContent()).isEqualTo("1.00");
        assertThat(xml.getElementsByTagName("tPag").item(0).getTextContent()).isEqualTo("17");
        assertThat(xml.getElementsByTagName("vPag").item(0).getTextContent()).isEqualTo("9.00");
        assertThat(xml.getElementsByTagName("tPag").item(1).getTextContent()).isEqualTo("01");
        assertThat(xml.getElementsByTagName("vPag").item(1).getTextContent()).isEqualTo("10.00");
        mockMvc.perform(authorized(post("/sales/{id}/fiscal-documents", saleId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Já existe uma nota autorizada para esta venda. Cancele-a antes de emitir outra"));
        String cancel = "{\"reason\":\"Cancelamento de teste fiscal\"}";
        mockMvc.perform(authorized(post("/sales/{id}/cancel", saleId)).contentType(MediaType.APPLICATION_JSON).content(cancel))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Cancele a nota fiscal antes de cancelar a venda"));
        mockMvc.perform(authorized(post("/fiscal-documents/{id}/cancel", id)).contentType(MediaType.APPLICATION_JSON).content(cancel))
                .andExpect(status().isOk());
        mockMvc.perform(authorized(post("/sales/{id}/cancel", saleId)).contentType(MediaType.APPLICATION_JSON).content(cancel))
                .andExpect(status().isOk());
        mockMvc.perform(authorized(post("/sales/{id}/fiscal-documents", saleId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Só é possível emitir nota de vendas concluídas"));
    }

    @Test
    void rejectsIncompleteSalesAndNonAdmins() throws Exception {
        mockMvc.perform(authorized(post("/sales/{id}/fiscal-documents", Long.MAX_VALUE)))
                .andExpect(status().isNotFound());
        long anonymous = createSale(null);
        mockMvc.perform(authorized(post("/sales/{id}/fiscal-documents", anonymous)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Informe um cliente com CPF ou CNPJ na venda para emitir a nota"));
        long saleId = createSale(client.getId());
        for (Role role : new Role[]{Role.OPERADOR, Role.MECANICO}) {
            String token = bearer(createUser(role.name() + "@sale-fiscal.test", role));
            mockMvc.perform(post("/sales/{id}/fiscal-documents", saleId).header("Authorization", token))
                    .andExpect(status().isForbidden());
            if (role == Role.OPERADOR) {
                mockMvc.perform(get("/sales/{id}", saleId).header("Authorization", token))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.fiscalDocuments").doesNotExist());
            }
        }
        product.setNcm(null);
        productRepository.save(product);
        mockMvc.perform(authorized(post("/sales/{id}/fiscal-documents", saleId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("NCM")));
    }

    private Document parse(byte[] xml) throws Exception {
        var factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        return factory.newDocumentBuilder().parse(new ByteArrayInputStream(xml));
    }
}
