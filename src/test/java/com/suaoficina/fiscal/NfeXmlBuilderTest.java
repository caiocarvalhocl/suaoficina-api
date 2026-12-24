package com.suaoficina.fiscal;

import com.suaoficina.client.Client;
import com.suaoficina.exception.BusinessException;
import com.suaoficina.payment.Payment;
import com.suaoficina.payment.PaymentMethod;
import com.suaoficina.product.Product;
import com.suaoficina.serviceorder.*;
import com.suaoficina.shared.TestDocuments;
import com.suaoficina.workshop.WorkshopSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.w3c.dom.*;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import static org.assertj.core.api.Assertions.*;

class NfeXmlBuilderTest {
    private final NfeXmlBuilder builder = new NfeXmlBuilder("VENDA & MERCADORIA", Clock.system(ZoneId.of("America/Manaus")));

    @ParameterizedTest
    @ValueSource(strings = {TestDocuments.CNPJ, TestDocuments.ALPHANUMERIC_CNPJ})
    void accessKeyContainsCnpjAndIndependentCheckDigit(String cnpj) {
        var workshop = workshop(cnpj);
        var document = document("102", "04", "99");
        String key = NfeAccessKey.create(workshop, document);
        assertThat(key).hasSize(44).startsWith("432612" + cnpj + "550010000000011");
        int sum = 0;
        int[] weights = {4, 3, 2, 9, 8, 7, 6, 5};
        for (int i = 0; i < 43; i++) {
            sum += (key.charAt(i) - 48) * weights[i % weights.length];
        }
        int remainder = sum % 11;
        assertThat(key.charAt(43) - '0').isEqualTo(remainder <= 1 ? 0 : 11 - remainder);
    }

    @ParameterizedTest
    @CsvSource({"102,ICMSSN102", "103,ICMSSN102", "300,ICMSSN102", "400,ICMSSN102",
            "40,ICMS40", "41,ICMS40", "50,ICMS40", "500,ICMSSN500", "60,ICMS60"})
    void emitsSupportedIcmsGroups(String code, String group) throws Exception {
        var document = document(code, "04", "49");
        Document xml = xml(document, List.of());
        assertThat(xml.getElementsByTagName(group).getLength()).isEqualTo(1);
        assertThat(value(xml, "CRT")).isEqualTo(code.length() == 3 ? "1" : "3");
        assertThat(tags(xml, group)).containsExactly("orig", code.length() == 3 ? "CSOSN" : "CST");
        assertThat(xml.getElementsByTagName("PISNT").getLength()).isEqualTo(1);
        assertThat(xml.getElementsByTagName("COFINSOutr").getLength()).isEqualTo(1);
    }

    @ParameterizedTest
    @CsvSource({"101,04,99,ICMS", "102,01,99,PIS", "102,04,01,COFINS"})
    void rejectsUnsupportedCodes(String icms, String pis, String cofins, String tax) {
        assertThatThrownBy(() -> xml(document(icms, pis, cofins), List.of()))
                .isInstanceOf(BusinessException.class).hasMessageContaining(tax).hasMessageContaining("não suportado");
    }

    @Test
    void emitsCorrectOrderAndHomologation() throws Exception {
        Document xml = xml(document("102", "04", "99"), List.of());
        assertThat(tags(xml, "ide")).containsExactly("cUF", "cNF", "natOp", "mod", "serie", "nNF", "dhEmi", "tpNF",
                "idDest", "cMunFG", "tpImp", "tpEmis", "cDV", "tpAmb", "finNFe", "indFinal", "indPres", "procEmi", "verProc");
        assertThat(tags(xml, "emit")).containsExactly("CNPJ", "xNome", "xFant", "enderEmit", "IE", "IM", "CNAE", "CRT");
        assertThat(tags(xml, "ICMSTot")).containsExactly("vBC", "vICMS", "vICMSDeson", "vFCP", "vBCST", "vST",
                "vFCPST", "vFCPSTRet", "vProd", "vFrete", "vSeg", "vDesc", "vII", "vIPI", "vIPIDevol", "vPIS",
                "vCOFINS", "vOutro", "vNF");
        assertThat(value(xml, "natOp")).isEqualTo("VENDA & MERCADORIA");
        assertThat(value(xml, "xProd")).isEqualTo("NOTA FISCAL EMITIDA EM AMBIENTE DE HOMOLOGACAO - SEM VALOR FISCAL");
        assertThat(value(xml, "dhEmi")).isEqualTo("2026-12-22T10:30:00-04:00");
        assertThat(value(xml, "vNF")).isEqualTo("9.00");
        assertThat(value(xml, "tPag")).isEqualTo("90");
        assertThat(value(xml, "vPag")).isEqualTo("0.00");
    }

    @ParameterizedTest
    @CsvSource({"CASH,01", "PIX,17", "CARD,99", "CREDIT_CARD,03", "DEBIT_CARD,04"})
    void mapsActivePayments(PaymentMethod method, String code) throws Exception {
        Payment active = Payment.builder().method(method).amount(new BigDecimal("9.00")).build();
        Payment reversed = Payment.builder().method(PaymentMethod.CASH).amount(BigDecimal.TEN)
                .reversedAt(LocalDateTime.now()).build();
        Document xml = xml(document("102", "04", "99"), List.of(active, reversed));
        assertThat(value(xml, "tPag")).isEqualTo(code);
        assertThat(value(xml, "vPag")).isEqualTo("9.00");
    }

    @Test
    void usesNoPaymentWhenRecordedAmountDoesNotMatch() throws Exception {
        Payment partial = Payment.builder().method(PaymentMethod.PIX).amount(BigDecimal.ONE).build();
        Document xml = xml(document("102", "04", "99"), List.of(partial));
        assertThat(value(xml, "tPag")).isEqualTo("90");
        assertThat(value(xml, "vPag")).isEqualTo("0.00");
    }

    @Test
    void allocatesMixedOrderPaymentByMethodAndClosesCents() throws Exception {
        var cash = Payment.builder().method(PaymentMethod.CASH).amount(new BigDecimal("10.00")).build();
        var pix = Payment.builder().method(PaymentMethod.PIX).amount(new BigDecimal("10.00")).build();
        var card = Payment.builder().method(PaymentMethod.CARD).amount(new BigDecimal("11.00")).build();
        var additionalCard = Payment.builder().method(PaymentMethod.CARD).amount(new BigDecimal("1.00")).build();
        var document = document("500", "04", "99");
        var service = ServiceOrderItem.builder().type(ServiceOrderItemType.SERVICE)
                .quantity(1).unitPrice(new BigDecimal("23.00")).totalPrice(new BigDecimal("23.00")).build();
        service.setId(2L);
        document.getServiceOrder().getItems().add(service);
        var xml = xml(document, List.of(cash, pix, card, additionalCard));
        NodeList values = xml.getElementsByTagName("vPag");
        assertThat(values.getLength()).isEqualTo(3);
        BigDecimal sum = BigDecimal.ZERO;
        for (int i = 0; i < values.getLength(); i++) {
            sum = sum.add(new BigDecimal(values.item(i).getTextContent()));
        }
        assertThat(sum).isEqualByComparingTo(value(xml, "vNF"));
    }

    @Test
    void closesDiscountAcrossTypesAndItems() {
        var order = document("102", "04", "99").getServiceOrder();
        order.setDiscountAmount(new BigDecimal("0.05"));
        for (int i = 2; i <= 4; i++) {
            var item = ServiceOrderItem.builder().type(i == 4 ? ServiceOrderItemType.SERVICE : ServiceOrderItemType.PART)
                    .quantity(1).unitPrice(BigDecimal.TEN).totalPrice(BigDecimal.TEN).build();
            item.setId((long) i);
            order.getItems().add(item);
        }
        var parts = FiscalAmounts.of(order, ServiceOrderItemType.PART);
        var services = FiscalAmounts.of(order, ServiceOrderItemType.SERVICE);
        assertThat(parts.discount()).isEqualByComparingTo("0.04");
        assertThat(services.discount()).isEqualByComparingTo("0.01");
        assertThat(parts.lines()).extracting(FiscalAmounts.Line::discount)
                .containsExactly(new BigDecimal("0.01"), new BigDecimal("0.01"), new BigDecimal("0.02"));
        assertThat(parts.total().add(services.total())).isEqualByComparingTo("39.95");
    }

    @Test
    void invalidModeFailsStartupAndGatewayIsDeterministic() {
        new ApplicationContextRunner().withUserConfiguration(FiscalConfigurationValidator.class)
                .withPropertyValues("app.fiscal.mode=production")
                .run(context -> assertThat(context).hasFailed().getFailure()
                        .hasRootCauseMessage("Modo fiscal não suportado nesta versão"));
        var gateway = new SimulatedFiscalGateway(Clock.fixed(Instant.parse("2026-12-22T13:30:00Z"), ZoneOffset.UTC));
        assertThat(SimulatedFiscalGateway.class.getDeclaredFields()).extracting(java.lang.reflect.Field::getType)
                .containsExactly(Clock.class);
        var document = document("102", "04", "99");
        assertThat(gateway.authorize(document)).matches("999[0-9]{12}").isEqualTo(gateway.authorize(document));
        assertThat(gateway.cancel(document, "Motivo de teste & <")).contains("110111", "&amp;", "&lt;");
    }

    private Document xml(FiscalDocument document, List<Payment> payments) throws Exception {
        String icmsCode = document.getServiceOrder().getItems().getFirst().getProduct().getIcmsCode();
        var workshop = workshop(TestDocuments.CNPJ,
                icmsCode.length() == 2 ? TaxRegime.REGIME_NORMAL : TaxRegime.SIMPLES_NACIONAL);
        document.assignAccessKey(NfeAccessKey.create(workshop, document));
        String content = builder.build(document, workshop, FiscalAmounts.of(document.getServiceOrder(), ServiceOrderItemType.PART), payments);
        var factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        return factory.newDocumentBuilder().parse(new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8)));
    }

    private List<String> tags(Document xml, String name) {
        NodeList nodes = xml.getElementsByTagName(name).item(0).getChildNodes();
        List<String> tags = new ArrayList<>();
        for (int i = 0; i < nodes.getLength(); i++) {
            tags.add(nodes.item(i).getNodeName());
        }
        return tags;
    }

    private String value(Document xml, String name) {
        return xml.getElementsByTagName(name).item(0).getTextContent();
    }

    private WorkshopSettings workshop(String cnpj) {
        return workshop(cnpj, TaxRegime.SIMPLES_NACIONAL);
    }

    private WorkshopSettings workshop(String cnpj, TaxRegime regime) {
        return WorkshopSettings.builder().name("Oficina").legalName("Oficina Ltda").document(cnpj)
                .stateRegistration("123456789").municipalRegistration("123").cnae("4541206").taxRegime(regime)
                .street("Rua A").number("1").district("Centro").city("Porto Alegre").cityCode("4314902").state("RS")
                .zipCode("90000000").build();
    }

    private FiscalDocument document(String icms, String pis, String cofins) {
        Client client = Client.builder().name("Cliente").documentNumber(TestDocuments.CPF)
                .icmsTaxpayerIndicator(IcmsTaxpayerIndicator.NAO_CONTRIBUINTE).street("Rua B").number("2")
                .district("Centro").city("Porto Alegre").cityCode("4314902").state("RS").zipCode("90000000").build();
        Product product = Product.builder().name("Filtro").ncm("84212300").origin(0).cfop("5102").icmsCode(icms)
                .pisCst(pis).cofinsCst(cofins).commercialUnit("UN").build();
        product.setId(1L);
        ServiceOrder order = ServiceOrder.builder().client(client).discountAmount(BigDecimal.ONE).build();
        order.setId(123L);
        ServiceOrderItem item = ServiceOrderItem.builder().type(ServiceOrderItemType.PART).product(product)
                .description("Filtro").quantity(1).unitPrice(BigDecimal.TEN).totalPrice(BigDecimal.TEN).build();
        item.setId(1L);
        order.getItems().add(item);
        return FiscalDocument.builder().serviceOrder(order).type(FiscalDocumentType.NFE).number(1).series(1)
                .issuedAt(LocalDateTime.of(2026, 12, 22, 10, 30)).build();
    }
}
