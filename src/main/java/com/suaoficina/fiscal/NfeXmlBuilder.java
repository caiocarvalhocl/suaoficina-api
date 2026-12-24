package com.suaoficina.fiscal;

import com.suaoficina.client.Client;
import com.suaoficina.exception.BusinessException;
import com.suaoficina.payment.Payment;
import com.suaoficina.payment.PaymentMethod;
import com.suaoficina.sale.SalePayment;
import com.suaoficina.product.Product;
import com.suaoficina.shared.DocumentValidator;
import com.suaoficina.workshop.WorkshopSettings;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.EnumMap;
import java.util.Map;
import java.time.Clock;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import static com.suaoficina.fiscal.FiscalXml.money;

@Component
public class NfeXmlBuilder {
    static final String NAMESPACE = "http://www.portalfiscal.inf.br/nfe";
    private final String operationNature;
    private final Clock clock;

    public NfeXmlBuilder(@Value("${app.fiscal.operation-nature:VENDA DE MERCADORIA}") String operationNature, Clock clock) {
        this.operationNature = operationNature;
        this.clock = clock;
    }

    String build(FiscalDocument document, WorkshopSettings workshop, FiscalAmounts amounts, List<Payment> payments) {
        return build(document, workshop, amounts, xml -> payments(xml, payments, amounts.total()));
    }

    String buildSale(FiscalDocument document, WorkshopSettings workshop, FiscalAmounts amounts, List<SalePayment> payments) {
        return build(document, workshop, amounts, xml -> {
            xml.start("pag");
            payments.stream().filter(payment -> payment.getReversedAt() == null)
                    .forEach(payment -> payment(xml, payment.getMethod(), payment.getAmount()));
            xml.end();
        });
    }

    private String build(FiscalDocument document, WorkshopSettings workshop, FiscalAmounts amounts,
            Consumer<FiscalXml> writePayments) {
        return FiscalXml.build(xml -> {
            xml.start("NFe");
            xml.namespace(NAMESPACE);
            xml.start("infNFe");
            xml.attribute("versao", "4.00");
            xml.attribute("Id", "NFe" + document.getAccessKey());
            Client client = document.client();
            ide(xml, document, workshop, client);
            emit(xml, workshop);
            dest(xml, client);
            int index = 1;
            for (FiscalAmounts.Line line : amounts.lines()) {
                detail(xml, line, index++, workshop);
            }
            totals(xml, amounts);
            xml.start("transp");
            xml.tag("modFrete", 9);
            xml.end();
            writePayments.accept(xml);
            xml.start("infAdic");
            xml.tag("infCpl", "Documento emitido em ambiente de simulação, sem valor fiscal. "
                    + (document.saleId() == null ? "OS #" : "Venda #") + document.sourceId() + ".");
            xml.end();
            xml.end();
            xml.end();
        });
    }

    private void ide(FiscalXml xml, FiscalDocument document, WorkshopSettings workshop, Client client) {
        String key = document.getAccessKey();
        xml.start("ide");
        xml.tag("cUF", key.substring(0, 2));
        xml.tag("cNF", key.substring(35, 43));
        xml.tag("natOp", operationNature, 60);
        xml.tag("mod", 55);
        xml.tag("serie", document.getSeries());
        xml.tag("nNF", document.getNumber());
        xml.tag("dhEmi", document.getIssuedAt().atZone(clock.getZone())
                .format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX")));
        xml.tag("tpNF", 1);
        xml.tag("idDest", workshop.getState().equals(client.getState()) ? 1 : 2);
        xml.tag("cMunFG", workshop.getCityCode());
        xml.tag("tpImp", 1);
        xml.tag("tpEmis", 1);
        xml.tag("cDV", key.substring(43));
        xml.tag("tpAmb", 2);
        xml.tag("finNFe", 1);
        xml.tag("indFinal", client.getIcmsTaxpayerIndicator().getCode() == 9 ? 1 : 0);
        xml.tag("indPres", 1);
        xml.tag("procEmi", 0);
        xml.tag("verProc", "SuaOficina-sim");
        xml.end();
    }

    private void emit(FiscalXml xml, WorkshopSettings workshop) {
        if (!workshop.getStateRegistration().matches("[0-9]+")) {
            throw new BusinessException("Emitente isento: IE obrigatória na NF-e");
        }
        xml.start("emit");
        xml.tag("CNPJ", DocumentValidator.normalizeCharacters(workshop.getDocument()));
        xml.tag("xNome", workshop.getLegalName(), 60);
        xml.tag("xFant", workshop.getName(), 60);
        address(xml, "enderEmit", workshop.getStreet(), workshop.getNumber(), workshop.getComplement(),
                workshop.getDistrict(), workshop.getCityCode(), workshop.getCity(), workshop.getState(),
                workshop.getZipCode(), workshop.getPhone());
        xml.tag("IE", workshop.getStateRegistration());
        xml.tag("IM", workshop.getMunicipalRegistration(), 15);
        if (FiscalText.trim(workshop.getMunicipalRegistration()) != null) {
            xml.tag("CNAE", workshop.getCnae());
        }
        xml.tag("CRT", workshop.getTaxRegime().getCode());
        xml.end();
    }

    private void dest(FiscalXml xml, Client client) {
        xml.start("dest");
        String document = DocumentValidator.normalizeCharacters(client.getDocumentNumber());
        xml.tag(document.length() == 14 ? "CNPJ" : "CPF", document);
        xml.tag("xNome", "NF-E EMITIDA EM AMBIENTE DE HOMOLOGACAO - SEM VALOR FISCAL");
        address(xml, "enderDest", client.getStreet(), client.getNumber(), client.getComplement(),
                client.getDistrict(), client.getCityCode(), client.getCity(), client.getState(),
                client.getZipCode(), client.getPhone());
        xml.tag("indIEDest", client.getIcmsTaxpayerIndicator().getCode());
        if (client.getIcmsTaxpayerIndicator() == IcmsTaxpayerIndicator.CONTRIBUINTE) {
            if (client.getStateRegistration() == null || !client.getStateRegistration().matches("[0-9]+")) {
                throw new BusinessException("Cliente contribuinte: IE obrigatória na NF-e");
            }
            xml.tag("IE", client.getStateRegistration());
        }
        xml.tag("email", client.getEmail(), 60);
        xml.end();
    }

    private void address(FiscalXml xml, String name, String street, String number, String complement,
            String district, String cityCode, String city, String state, String zip, String phone) {
        xml.start(name);
        xml.tag("xLgr", street, 60);
        xml.tag("nro", number, 60);
        xml.tag("xCpl", complement, 60);
        xml.tag("xBairro", district, 60);
        xml.tag("cMun", cityCode);
        xml.tag("xMun", city, 60);
        xml.tag("UF", state);
        xml.tag("CEP", FiscalText.zipCode(zip));
        xml.tag("cPais", 1058);
        xml.tag("xPais", "BRASIL");
        String digits = phone == null ? "" : phone.replaceAll("[^0-9]", "");
        if (digits.matches("[0-9]{6,14}")) {
            xml.tag("fone", digits);
        }
        xml.end();
    }

    private void detail(FiscalXml xml, FiscalAmounts.Line line, int index, WorkshopSettings workshop) {
        var item = line.item();
        Product product = item.product();
        String unit = FiscalText.trim(product.getCommercialUnit()) == null ? product.getUnit() : product.getCommercialUnit();
        xml.start("det");
        xml.attribute("nItem", Integer.toString(index));
        xml.start("prod");
        xml.tag("cProd", product.getId());
        xml.tag("cEAN", "SEM GTIN");
        xml.tag("xProd", index == 1 ? "NOTA FISCAL EMITIDA EM AMBIENTE DE HOMOLOGACAO - SEM VALOR FISCAL" : item.description(), 120);
        xml.tag("NCM", product.getNcm());
        xml.tag("CEST", product.getCest());
        xml.tag("CFOP", FiscalText.trim(product.getCfop()) == null ? workshop.getDefaultCfop() : product.getCfop());
        xml.tag("uCom", unit, 6);
        xml.tag("qCom", item.quantity());
        xml.tag("vUnCom", money(item.unitPrice()));
        xml.tag("vProd", money(item.totalPrice()));
        xml.tag("cEANTrib", "SEM GTIN");
        xml.tag("uTrib", unit, 6);
        xml.tag("qTrib", item.quantity());
        xml.tag("vUnTrib", money(item.unitPrice()));
        if (line.discount().signum() > 0) {
            xml.tag("vDesc", money(line.discount()));
        }
        xml.tag("indTot", 1);
        xml.end();
        xml.start("imposto");
        icms(xml, product);
        contribution(xml, "PIS", product.getPisCst());
        contribution(xml, "COFINS", product.getCofinsCst());
        xml.end();
        xml.end();
    }

    private void icms(FiscalXml xml, Product product) {
        String code = product.getIcmsCode();
        boolean simples = Set.of("102", "103", "300", "400", "500").contains(code);
        if (!simples && !Set.of("40", "41", "50", "60").contains(code)) {
            throw new BusinessException("Código ICMS " + code + " não suportado na simulação");
        }
        xml.start("ICMS");
        xml.start(switch (code) {
            case "500" -> "ICMSSN500";
            case "60" -> "ICMS60";
            default -> simples ? "ICMSSN102" : "ICMS40";
        });
        xml.tag("orig", product.getOrigin());
        xml.tag(simples ? "CSOSN" : "CST", code);
        xml.end();
        xml.end();
    }

    private void contribution(FiscalXml xml, String name, String code) {
        boolean exempt = Set.of("04", "05", "06", "07", "08", "09").contains(code);
        if (!exempt && !Set.of("49", "99").contains(code)) {
            throw new BusinessException("Código " + name + " " + code + " não suportado na simulação");
        }
        xml.start(name);
        xml.start(name + (exempt ? "NT" : "Outr"));
        xml.tag("CST", code);
        if (!exempt) {
            xml.tag("vBC", "0.00");
            xml.tag("p" + name, "0.0000");
            xml.tag("v" + name, "0.00");
        }
        xml.end();
        xml.end();
    }

    private void totals(FiscalXml xml, FiscalAmounts amounts) {
        xml.start("total");
        xml.start("ICMSTot");
        for (String name : List.of("vBC", "vICMS", "vICMSDeson", "vFCP", "vBCST", "vST", "vFCPST", "vFCPSTRet")) {
            xml.tag(name, "0.00");
        }
        xml.tag("vProd", money(amounts.gross()));
        xml.tag("vFrete", "0.00");
        xml.tag("vSeg", "0.00");
        xml.tag("vDesc", money(amounts.discount()));
        for (String name : List.of("vII", "vIPI", "vIPIDevol", "vPIS", "vCOFINS", "vOutro")) {
            xml.tag(name, "0.00");
        }
        xml.tag("vNF", money(amounts.total()));
        xml.end();
        xml.end();
    }

    private void payments(FiscalXml xml, List<Payment> payments, BigDecimal total) {
        List<Payment> active = payments.stream().filter(payment -> !payment.isReversed()).toList();
        BigDecimal paid = active.stream().map(Payment::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        xml.start("pag");
        if (active.isEmpty() || paid.signum() <= 0 || paid.compareTo(total) < 0) {
            xml.start("detPag");
            xml.tag("tPag", "90");
            xml.tag("vPag", "0.00");
            xml.end();
        } else {
            Map<PaymentMethod, BigDecimal> byMethod = new EnumMap<>(PaymentMethod.class);
            for (Payment payment : active) {
                byMethod.merge(payment.getMethod(), payment.getAmount(), BigDecimal::add);
            }
            PaymentMethod largest = byMethod.entrySet().stream().max(Map.Entry.comparingByValue())
                    .orElseThrow().getKey();
            Map<PaymentMethod, BigDecimal> allocated = new EnumMap<>(PaymentMethod.class);
            BigDecimal remaining = total;
            for (var entry : byMethod.entrySet()) {
                if (entry.getKey() != largest) {
                    BigDecimal amount = total.multiply(entry.getValue()).divide(paid, 2, RoundingMode.HALF_UP);
                    allocated.put(entry.getKey(), amount);
                    remaining = remaining.subtract(amount);
                }
            }
            allocated.put(largest, remaining);
            for (var entry : allocated.entrySet()) {
                payment(xml, entry.getKey(), entry.getValue());
            }
        }
        xml.end();
    }

    private void payment(FiscalXml xml, PaymentMethod method, BigDecimal amount) {
        xml.start("detPag");
        String code = switch (method) {
            case CASH -> "01";
            case PIX -> "17";
            case CARD -> "99";
            case CREDIT_CARD -> "03";
            case DEBIT_CARD -> "04";
        };
        xml.tag("tPag", code);
        if ("99".equals(code)) {
            xml.tag("xPag", "CARTAO");
        }
        xml.tag("vPag", money(amount));
        xml.end();
    }
}
