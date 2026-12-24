package com.suaoficina.product;

import com.suaoficina.category.CategoryRepository;
import com.suaoficina.exception.BusinessException;
import com.suaoficina.exception.InvalidSortException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProductFilterServiceTest {

    @Mock
    private ProductRepository productRepository;

    @Mock
    private CategoryRepository categoryRepository;

    @Mock
    private StockMovementRepository stockMovementRepository;

    @InjectMocks
    private ProductService productService;

    private final Pageable pageable = PageRequest.of(0, 20);

    private ProductFilter filter(String search, Boolean active, Long categoryId, StockSituation situation,
            MovementType type, LocalDate from, LocalDate to) {
        return new ProductFilter(search, active, categoryId, situation, type, from, to);
    }

    @Test
    @DisplayName("deve deixar os filtros opcionais nulos e sem filtro de movimentação")
    void shouldLeaveOptionalFiltersNull() {
        when(productRepository.search(anyString(), any(), any(), any(), anyBoolean(), any(), any(), any(),
                any(Pageable.class))).thenReturn(new PageImpl<>(List.of()));

        productService.findAll(filter(null, null, null, null, null, null, null), pageable);

        verify(productRepository).search("", null, null, null, false, null, null, null, pageable);
    }

    @Test
    @DisplayName("deve repassar categoria, situação do estoque e busca")
    void shouldPassCategoryStockSituationAndSearch() {
        when(productRepository.search(anyString(), any(), any(), any(), anyBoolean(), any(), any(), any(),
                any(Pageable.class))).thenReturn(new PageImpl<>(List.of()));

        productService.findAll(filter(" óleo ", true, 3L, StockSituation.LOW, null, null, null), pageable);

        verify(productRepository).search("óleo", true, 3L, "LOW", false, null, null, null, pageable);
    }

    @Test
    @DisplayName("deve filtrar por movimentação só pelo tipo")
    void shouldFilterByMovementTypeOnly() {
        when(productRepository.search(anyString(), any(), any(), any(), anyBoolean(), any(), any(), any(),
                any(Pageable.class))).thenReturn(new PageImpl<>(List.of()));

        productService.findAll(filter(null, null, null, null, MovementType.OUT, null, null), pageable);

        verify(productRepository).search("", null, null, null, true, MovementType.OUT, null, null, pageable);
    }

    @Test
    @DisplayName("deve filtrar por movimentação só pelo período, incluindo o último dia")
    void shouldFilterByMovementPeriodOnly() {
        when(productRepository.search(anyString(), any(), any(), any(), anyBoolean(), any(), any(), any(),
                any(Pageable.class))).thenReturn(new PageImpl<>(List.of()));

        productService.findAll(filter(null, null, null, null, null, LocalDate.of(2026, 3, 1),
                LocalDate.of(2026, 3, 31)), pageable);

        verify(productRepository).search("", null, null, null, true, null, LocalDateTime.of(2026, 3, 1, 0, 0),
                LocalDateTime.of(2026, 4, 1, 0, 0), pageable);
    }

    @Test
    @DisplayName("deve recusar o período de movimentação com a data inicial posterior à final")
    void shouldRejectInvertedMovementPeriod() {
        assertThatThrownBy(() -> productService.findAll(filter(null, null, null, null, MovementType.IN,
                LocalDate.of(2026, 3, 2), LocalDate.of(2026, 3, 1)), pageable))
                .isInstanceOf(BusinessException.class)
                .hasMessage("A data inicial de movimentação não pode ser posterior à data final");

        verifyNoInteractions(productRepository);
    }

    @Test
    @DisplayName("deve recusar ordenação pelo preço de custo, que o mecânico não pode ver")
    void shouldRejectSortByCostPrice() {
        assertThatThrownBy(() -> productService.findAll(filter(null, null, null, null, null, null, null),
                PageRequest.of(0, 20, Sort.by("costPrice"))))
                .isInstanceOf(InvalidSortException.class);

        verifyNoInteractions(productRepository);
    }

    @Test
    @DisplayName("deve aceitar a ordenação pelo nome da categoria acrescentando o id como desempate")
    void shouldAcceptSortByCategoryName() {
        when(productRepository.search(anyString(), any(), any(), any(), anyBoolean(), any(), any(), any(),
                any(Pageable.class))).thenReturn(new PageImpl<>(List.of()));
        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);

        productService.findAll(filter(null, null, null, null, null, null, null),
                PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "category.name")));

        verify(productRepository).search(anyString(), any(), any(), any(), anyBoolean(), any(), any(), any(),
                captor.capture());
        assertThat(captor.getValue().getSort().stream().map(Sort.Order::getProperty))
                .containsExactly("category.name", "id");
    }

    @Test
    @DisplayName("deve recusar campo de ordenação fora da lista no histórico de estoque")
    void shouldRejectUnknownSortFieldInHistory() {
        assertThatThrownBy(() -> productService.getStockMovements(1L, PageRequest.of(0, 20, Sort.by("reason"))))
                .isInstanceOf(InvalidSortException.class);

        verifyNoInteractions(stockMovementRepository);
    }
}
