package com.suaoficina.fiscal;

import com.suaoficina.client.Client;
import com.suaoficina.client.ClientRepository;
import com.suaoficina.product.Product;
import com.suaoficina.product.ProductRepository;
import com.suaoficina.workshop.WorkshopSettings;
import com.suaoficina.workshop.WorkshopSettingsRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.SliceImpl;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class FiscalReadinessServiceTest {

    @Test
    void summarizesAllActiveRecordsAcrossBatches() {
        var workshops = mock(WorkshopSettingsRepository.class);
        var products = mock(ProductRepository.class);
        var clients = mock(ClientRepository.class);
        var catalog = mock(MunicipalityCatalog.class);
        var entities = mock(EntityManager.class);
        var first = PageRequest.of(0, 500);
        var second = PageRequest.of(1, 500);
        var client = Client.builder().name("Cliente").build();
        var product = Product.builder().name("Peça").build();
        when(workshops.findById(WorkshopSettings.ID)).thenReturn(Optional.empty());
        when(products.findByActiveTrueOrderByIdAsc(first)).thenReturn(new SliceImpl<>(List.of(product), first, false));
        when(clients.findByActiveTrueOrderByIdAsc(first)).thenReturn(new SliceImpl<>(List.of(client), first, true));
        when(clients.findByActiveTrueOrderByIdAsc(second)).thenReturn(new SliceImpl<>(List.of(Client.builder().name("Outro").build()), second, false));

        var response = new FiscalReadinessService(workshops, products, clients, catalog, entities).find();

        assertThat(response.products().total()).isEqualTo(1);
        assertThat(response.products().ready()).isZero();
        assertThat(response.clients().total()).isEqualTo(2);
        assertThat(response.clients().ready()).isZero();
        assertThat(response.clients().missing()).hasSize(2);
        verify(entities).detach(client);
        verify(entities).detach(product);
    }
}
