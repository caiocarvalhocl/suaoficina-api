package com.suaoficina.product;

import com.suaoficina.category.Category;
import com.suaoficina.category.CategoryRepository;
import com.suaoficina.exception.BusinessException;
import com.suaoficina.exception.ResourceNotFoundException;
import com.suaoficina.user.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ProductServiceTest {

    @Mock
    private ProductRepository productRepository;

    @Mock
    private CategoryRepository categoryRepository;

    @Mock
    private StockMovementRepository stockMovementRepository;

    @InjectMocks
    private ProductService productService;

    private Product product;
    private Category category;
    private ProductRequest productRequest;
    private User user;

    @BeforeEach
    void setUp() {
        category = Category.builder()
                .name("Óleo e Lubrificantes")
                .active(true)
                .build();
        category.setId(1L);

        product = Product.builder()
                .name("Óleo Motor 10W40")
                .barcode("7891234567890")
                .category(category)
                .costPrice(new BigDecimal("25.00"))
                .salePrice(new BigDecimal("45.00"))
                .stockQuantity(50)
                .minimumStock(10)
                .unit("UN")
                .active(true)
                .stockMovements(Collections.emptyList())
                .build();
        product.setId(1L);

        productRequest = ProductRequest.builder()
                .name("Óleo Motor 10W40")
                .barcode("7891234567890")
                .categoryId(1L)
                .costPrice(new BigDecimal("25.00"))
                .salePrice(new BigDecimal("45.00"))
                .stockQuantity(50)
                .minimumStock(10)
                .unit("UN")
                .build();

        user = User.builder()
                .name("Admin")
                .email("admin@suaoficina.example")
                .build();
        user.setId(1L);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "50,25.00,10,40.00,27.50",
            "0,25.00,3,40.00,40.00",
            "5,,3,40.00,40.00",
            "2,10.00,1,10.01,10.00",
            "1,10.00,1,10.01,10.01",
            "50,25.00,10,,25.00",
            "-2,25.00,3,40.00,40.00"
    })
    void shouldUpdateWeightedCost(int stock, String oldCost, int quantity, String unitCost, String expected) {
        product.setStockQuantity(stock);
        product.setCostPrice(oldCost == null ? null : new BigDecimal(oldCost));
        BigDecimal input = unitCost == null ? null : new BigDecimal(unitCost);
        when(productRepository.findByIdWithLock(1L)).thenReturn(Optional.of(product));
        when(stockMovementRepository.save(any(StockMovement.class))).thenAnswer(invocation -> invocation.getArgument(0));
        StockMovementResponse response = productService.addStockMovement(1L,
                new StockMovementRequest(MovementType.IN, quantity, "Compra", null, input, null), user);
        assertThat(product.getCostPrice()).isEqualByComparingTo(expected);
        assertThat(response.costPriceAfter()).isEqualByComparingTo(expected);
        assertThat(response.costPriceBefore()).isEqualTo(oldCost == null ? null : new BigDecimal(oldCost));
        assertThat(response.unitCost()).isEqualTo(input);
        assertThat(response.withoutPurchaseDetails().costPriceAfter()).isNull();
    }

    @Nested
    @DisplayName("create")
    class Create {

        @Test
        @DisplayName("deve criar produto com sucesso")
        void shouldCreateProductSuccessfully() {
            when(productRepository.existsByBarcode("7891234567890")).thenReturn(false);
            when(categoryRepository.findById(1L)).thenReturn(Optional.of(category));
            when(productRepository.save(any(Product.class))).thenReturn(product);

            ProductResponse result = productService.create(productRequest);

            assertThat(result.name()).isEqualTo("Óleo Motor 10W40");
            assertThat(result.categoryName()).isEqualTo("Óleo e Lubrificantes");
            verify(productRepository).save(any(Product.class));
        }

        @Test
        @DisplayName("deve criar produto sem categoria")
        void shouldCreateProductWithoutCategory() {
            productRequest = productRequest.toBuilder().categoryId(null).build();
            Product productWithoutCategory = Product.builder()
                    .name("Óleo Motor 10W40")
                    .salePrice(new BigDecimal("45.00"))
                    .stockQuantity(50)
                    .build();
            productWithoutCategory.setId(1L);

            when(productRepository.existsByBarcode("7891234567890")).thenReturn(false);
            when(productRepository.save(any(Product.class))).thenReturn(productWithoutCategory);

            ProductResponse result = productService.create(productRequest);

            assertThat(result.categoryName()).isNull();
            verify(categoryRepository, never()).findById(any());
        }

        @ParameterizedTest
        @ValueSource(strings = { "", "   " })
        @DisplayName("deve gravar código de barras em branco como nulo")
        void shouldSaveBlankBarcodeAsNull(String blank) {
            productRequest = productRequest.toBuilder().barcode(blank).build();
            when(categoryRepository.findById(1L)).thenReturn(Optional.of(category));
            when(productRepository.save(any(Product.class))).thenAnswer(i -> i.getArgument(0));

            productService.create(productRequest);

            ArgumentCaptor<Product> saved = ArgumentCaptor.forClass(Product.class);
            verify(productRepository).save(saved.capture());
            assertThat(saved.getValue().getBarcode()).isNull();
            verify(productRepository, never()).existsByBarcode(any());
        }

        @Test
        @DisplayName("deve lançar exceção quando código de barras duplicado")
        void shouldThrowExceptionWhenBarcodeDuplicated() {
            when(productRepository.existsByBarcode("7891234567890")).thenReturn(true);

            assertThatThrownBy(() -> productService.create(productRequest))
                    .isInstanceOf(BusinessException.class)
                    .hasMessageContaining("código de barras");

            verify(productRepository, never()).save(any());
        }

        @Test
        @DisplayName("deve lançar exceção quando categoria não encontrada")
        void shouldThrowExceptionWhenCategoryNotFound() {
            when(productRepository.existsByBarcode("7891234567890")).thenReturn(false);
            when(categoryRepository.findById(1L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> productService.create(productRequest))
                    .isInstanceOf(ResourceNotFoundException.class);
        }
    }

    @Nested
    @DisplayName("update")
    class Update {

        @ParameterizedTest
        @ValueSource(strings = { "", "   " })
        @DisplayName("deve gravar código de barras em branco como nulo ao atualizar")
        void shouldSaveBlankBarcodeAsNullOnUpdate(String blank) {
            productRequest = productRequest.toBuilder().barcode(blank).build();
            when(productRepository.findById(1L)).thenReturn(Optional.of(product));
            when(categoryRepository.findById(1L)).thenReturn(Optional.of(category));
            when(productRepository.save(any(Product.class))).thenAnswer(i -> i.getArgument(0));

            productService.update(1L, productRequest);

            ArgumentCaptor<Product> saved = ArgumentCaptor.forClass(Product.class);
            verify(productRepository).save(saved.capture());
            assertThat(saved.getValue().getBarcode()).isNull();
        }
    }

    @Nested
    @DisplayName("findById")
    class FindById {

        @Test
        @DisplayName("deve retornar produto quando encontrado")
        void shouldReturnProductWhenFound() {
            when(productRepository.findById(1L)).thenReturn(Optional.of(product));

            ProductResponse result = productService.findById(1L);

            assertThat(result.id()).isEqualTo(1L);
            assertThat(result.name()).isEqualTo("Óleo Motor 10W40");
        }

        @Test
        @DisplayName("deve lançar exceção quando não encontrado")
        void shouldThrowExceptionWhenNotFound() {
            when(productRepository.findById(99L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> productService.findById(99L))
                    .isInstanceOf(ResourceNotFoundException.class);
        }
    }

    @Nested
    @DisplayName("lowStock")
    class LowStock {

        @Test
        @DisplayName("deve identificar produto com estoque baixo")
        void shouldIdentifyLowStockProduct() {
            product.setStockQuantity(5);
            product.setMinimumStock(10);
            when(productRepository.findById(1L)).thenReturn(Optional.of(product));

            ProductResponse result = productService.findById(1L);

            assertThat(result.lowStock()).isTrue();
        }

        @Test
        @DisplayName("deve identificar produto com estoque ok")
        void shouldIdentifyOkStockProduct() {
            product.setStockQuantity(50);
            product.setMinimumStock(10);
            when(productRepository.findById(1L)).thenReturn(Optional.of(product));

            ProductResponse result = productService.findById(1L);

            assertThat(result.lowStock()).isFalse();
        }

        @Test
        @DisplayName("deve identificar estoque baixo quando igual ao mínimo")
        void shouldIdentifyLowStockWhenEqualToMinimum() {
            product.setStockQuantity(10);
            product.setMinimumStock(10);
            when(productRepository.findById(1L)).thenReturn(Optional.of(product));

            ProductResponse result = productService.findById(1L);

            assertThat(result.lowStock()).isTrue();
        }
    }

    @Nested
    @DisplayName("addStockMovement")
    class AddStockMovement {

        @Test
        void shouldRejectOverflowWithoutChangingStock() {
            product.setStockQuantity(Integer.MAX_VALUE);
            when(productRepository.findByIdWithLock(1L)).thenReturn(Optional.of(product));
            StockMovementRequest request = new StockMovementRequest(MovementType.IN, 1, null);

            assertThatThrownBy(() -> productService.addStockMovement(1L, request, user))
                    .isInstanceOf(BusinessException.class)
                    .hasMessage("Quantidade resultante excede o limite permitido");
            assertThat(product.getStockQuantity()).isEqualTo(Integer.MAX_VALUE);
            verify(productRepository, never()).save(any());
            verifyNoInteractions(stockMovementRepository);
        }


        @Test
        @DisplayName("deve adicionar entrada de estoque")
        void shouldAddStockIn() {
            StockMovementRequest request = StockMovementRequest.builder()
                    .type(MovementType.IN)
                    .quantity(20)
                    .reason("Compra fornecedor")
                    .build();

            when(productRepository.findByIdWithLock(1L)).thenReturn(Optional.of(product));
            when(productRepository.save(any(Product.class))).thenAnswer(i -> i.getArgument(0));
            when(stockMovementRepository.save(any(StockMovement.class))).thenAnswer(i -> {
                StockMovement mov = i.getArgument(0);
                assertThat(mov.getServiceOrder()).isNull();
                mov.setId(1L);
                return mov;
            });

            StockMovementResponse result = productService.addStockMovement(1L, request, user);

            assertThat(result.previousQuantity()).isEqualTo(50);
            assertThat(result.newQuantity()).isEqualTo(70);
            assertThat(result.type()).isEqualTo(MovementType.IN);
        }

        @Test
        @DisplayName("deve adicionar saída de estoque")
        void shouldAddStockOut() {
            StockMovementRequest request = StockMovementRequest.builder()
                    .type(MovementType.OUT)
                    .quantity(10)
                    .reason("Venda")
                    .build();

            when(productRepository.findByIdWithLock(1L)).thenReturn(Optional.of(product));
            when(productRepository.save(any(Product.class))).thenAnswer(i -> i.getArgument(0));
            when(stockMovementRepository.save(any(StockMovement.class))).thenAnswer(i -> {
                StockMovement mov = i.getArgument(0);
                mov.setId(1L);
                return mov;
            });

            StockMovementResponse result = productService.addStockMovement(1L, request, user);

            assertThat(result.previousQuantity()).isEqualTo(50);
            assertThat(result.newQuantity()).isEqualTo(40);
            assertThat(result.type()).isEqualTo(MovementType.OUT);
        }

        @Test
        @DisplayName("deve lançar exceção quando saída maior que estoque")
        void shouldThrowExceptionWhenOutExceedsStock() {
            StockMovementRequest request = StockMovementRequest.builder()
                    .type(MovementType.OUT)
                    .quantity(100)
                    .build();

            when(productRepository.findByIdWithLock(1L)).thenReturn(Optional.of(product));

            assertThatThrownBy(() -> productService.addStockMovement(1L, request, user))
                    .isInstanceOf(BusinessException.class)
                    .hasMessageContaining("Estoque insuficiente");
        }

        @Test
        @DisplayName("deve fazer ajuste de estoque")
        void shouldAdjustStock() {
            StockMovementRequest request = StockMovementRequest.builder()
                    .type(MovementType.ADJUSTMENT)
                    .quantity(30)
                    .reason("Ajuste inventário")
                    .build();

            when(productRepository.findByIdWithLock(1L)).thenReturn(Optional.of(product));
            when(productRepository.save(any(Product.class))).thenAnswer(i -> i.getArgument(0));
            when(stockMovementRepository.save(any(StockMovement.class))).thenAnswer(i -> {
                StockMovement mov = i.getArgument(0);
                mov.setId(1L);
                return mov;
            });

            StockMovementResponse result = productService.addStockMovement(1L, request, user);

            assertThat(result.previousQuantity()).isEqualTo(50);
            assertThat(result.newQuantity()).isEqualTo(30);
            assertThat(result.type()).isEqualTo(MovementType.ADJUSTMENT);
        }

        @Test
        @DisplayName("deve fazer ajuste de estoque para zero")
        void shouldAdjustStockToZero() {
            StockMovementRequest request = StockMovementRequest.builder()
                    .type(MovementType.ADJUSTMENT)
                    .quantity(0)
                    .reason("Ajuste inventário")
                    .build();

            when(productRepository.findByIdWithLock(1L)).thenReturn(Optional.of(product));
            when(productRepository.save(any(Product.class))).thenAnswer(i -> i.getArgument(0));
            when(stockMovementRepository.save(any(StockMovement.class))).thenAnswer(i -> {
                StockMovement mov = i.getArgument(0);
                mov.setId(1L);
                return mov;
            });

            StockMovementResponse result = productService.addStockMovement(1L, request, user);

            assertThat(result.previousQuantity()).isEqualTo(50);
            assertThat(result.newQuantity()).isEqualTo(0);
            assertThat(result.type()).isEqualTo(MovementType.ADJUSTMENT);
        }

        @ParameterizedTest
        @EnumSource(value = MovementType.class, names = { "IN", "OUT" })
        @DisplayName("deve recusar entrada ou saída com quantidade zero")
        void shouldRejectZeroQuantityForEntryAndExit(MovementType type) {
            StockMovementRequest request = StockMovementRequest.builder()
                    .type(type)
                    .quantity(0)
                    .build();

            assertThatThrownBy(() -> productService.addStockMovement(1L, request, user))
                    .isInstanceOf(BusinessException.class)
                    .hasMessage("Quantidade deve ser maior que zero");

            verifyNoInteractions(stockMovementRepository);
        }
    }

    @Nested
    @DisplayName("toggleStatus")
    class ToggleStatus {

        @Test
        @DisplayName("deve desativar produto ativo")
        void shouldDeactivateActiveProduct() {
            product.setActive(true);
            when(productRepository.findById(1L)).thenReturn(Optional.of(product));
            when(productRepository.save(any(Product.class))).thenAnswer(i -> i.getArgument(0));

            ProductResponse result = productService.toggleStatus(1L);

            assertThat(result.active()).isFalse();
        }

        @Test
        @DisplayName("deve ativar produto inativo")
        void shouldActivateInactiveProduct() {
            product.setActive(false);
            when(productRepository.findById(1L)).thenReturn(Optional.of(product));
            when(productRepository.save(any(Product.class))).thenAnswer(i -> i.getArgument(0));

            ProductResponse result = productService.toggleStatus(1L);

            assertThat(result.active()).isTrue();
        }
    }
}
