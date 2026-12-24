package com.suaoficina.fiscal;

import com.suaoficina.client.Client;
import com.suaoficina.shared.DocumentValidator;
import com.suaoficina.workshop.WorkshopSettings;
import org.springframework.stereotype.Component;
import java.math.BigDecimal;
import java.math.RoundingMode;
import static com.suaoficina.fiscal.FiscalXml.money;

@Component
public class NfseXmlBuilder {
    String build(FiscalDocument document, WorkshopSettings workshop, FiscalAmounts amounts, String protocol) {
        return FiscalXml.build(xml -> {
            xml.start("NFSeSimulada");
            xml.attribute("versao", "1.0");
            xml.attribute("ambiente", "SIMULACAO");
            xml.start("prestador");
            xml.tag("CNPJ", DocumentValidator.normalizeCharacters(workshop.getDocument()));
            xml.tag("razaoSocial", workshop.getLegalName());
            xml.tag("IM", workshop.getMunicipalRegistration());
            address(xml, workshop.getStreet(), workshop.getNumber(), workshop.getComplement(), workshop.getDistrict(),
                    workshop.getCity(), workshop.getCityCode(), workshop.getState(), workshop.getZipCode());
            xml.tag("CNAE", workshop.getCnae());
            xml.tag("regime", workshop.getTaxRegime());
            xml.end();
            Client client = document.getServiceOrder().getClient();
            xml.start("tomador");
            xml.tag("documento", client.getDocumentNumber());
            xml.tag("nome", client.getName());
            address(xml, client.getStreet(), client.getNumber(), client.getComplement(), client.getDistrict(),
                    client.getCity(), client.getCityCode(), client.getState(), client.getZipCode());
            xml.end();
            xml.start("servicos");
            for (FiscalAmounts.Line line : amounts.lines()) {
                var item = line.item();
                xml.start("servico");
                xml.tag("descricao", item.description());
                xml.tag("quantidade", item.quantity());
                xml.tag("valorUnitario", money(item.unitPrice()));
                xml.tag("valor", money(item.totalPrice()));
                xml.tag("desconto", money(line.discount()));
                xml.end();
            }
            xml.end();
            xml.tag("itemListaServico", workshop.getServiceCode());
            xml.tag("aliquotaIss", workshop.getIssRate().toPlainString());
            xml.tag("baseCalculo", money(amounts.total()));
            BigDecimal iss = amounts.total().multiply(workshop.getIssRate()).movePointLeft(2)
                    .setScale(2, RoundingMode.HALF_UP);
            xml.tag("valorIss", money(iss));
            xml.tag("valorLiquido", money(amounts.total()));
            xml.tag("descontos", money(amounts.discount()));
            xml.tag("numero", document.getNumber());
            xml.tag("serie", document.getSeries());
            xml.tag("codigoVerificacao", protocol);
            xml.tag("dataEmissao", document.getIssuedAt());
            xml.tag("aviso", "Documento simulado, sem valor fiscal");
            xml.end();
        });
    }

    private void address(FiscalXml xml, String street, String number, String complement, String district, String city,
            String cityCode, String state, String zip) {
        xml.start("endereco");
        xml.tag("logradouro", street);
        xml.tag("numero", number);
        xml.tag("complemento", complement);
        xml.tag("bairro", district);
        xml.tag("cidade", city);
        xml.tag("codigoMunicipio", cityCode);
        xml.tag("UF", state);
        xml.tag("CEP", FiscalText.zipCode(zip));
        xml.end();
    }
}
