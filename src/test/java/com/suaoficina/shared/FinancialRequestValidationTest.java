package com.suaoficina.shared;

import com.suaoficina.product.MovementType;
import com.suaoficina.product.ProductRequest;
import com.suaoficina.product.StockMovementRequest;
import com.suaoficina.serviceorder.ServiceOrderItemRequest;
import com.suaoficina.serviceorder.ServiceOrderItemType;
import com.suaoficina.serviceorder.ServiceOrderRequest;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class FinancialRequestValidationTest {

    @Test
    void shouldRejectExcessiveMoneyAndQuantities() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            var product = ProductRequest.builder().name("Part").salePrice(new BigDecimal("100000000"))
                    .costPrice(new BigDecimal("1.001")).stockQuantity(1_000_001).minimumStock(1_000_001).build();
            assertThat(validator.validate(product)).extracting(v -> v.getPropertyPath().toString())
                    .containsExactlyInAnyOrder("salePrice", "costPrice", "stockQuantity", "minimumStock");

            var item = ServiceOrderItemRequest.builder().type(ServiceOrderItemType.values()[0])
                    .description("Item").quantity(1_000_001).unitPrice(new BigDecimal("1.001")).build();
            assertThat(validator.validate(item)).extracting(v -> v.getPropertyPath().toString())
                    .containsExactlyInAnyOrder("quantity", "unitPrice");

            var order = ServiceOrderRequest.builder().clientId(1L).vehicleId(1L)
                    .discountAmount(new BigDecimal("100000000")).notes("a".repeat(2001)).build();
            assertThat(validator.validate(order)).extracting(v -> v.getPropertyPath().toString())
                    .containsExactlyInAnyOrder("discountAmount", "notes");

            assertThat(validator.validate(new StockMovementRequest(MovementType.IN, 1_000_001, null)))
                    .extracting(v -> v.getPropertyPath().toString()).containsExactly("quantity");
            var purchase = StockMovementRequest.builder().type(MovementType.IN).quantity(1)
                    .unitCost(new BigDecimal("100000000.01")).invoiceNumber("a".repeat(61)).build();
            assertThat(validator.validate(purchase)).extracting(v -> v.getPropertyPath().toString())
                    .containsExactlyInAnyOrder("unitCost", "invoiceNumber");
            assertThat(validator.validate(purchase.toBuilder().unitCost(BigDecimal.ZERO)
                    .invoiceNumber("NF 1").build())).extracting(v -> v.getPropertyPath().toString())
                    .containsExactly("unitCost");
            assertThat(validator.validate(purchase.toBuilder().unitCost(new BigDecimal("99999999.99"))
                    .invoiceNumber("NF 1").build())).isEmpty();
            assertThat(validator.validate(product.toBuilder().salePrice(new BigDecimal("99999999.99"))
                    .costPrice(BigDecimal.ZERO).stockQuantity(1_000_000).minimumStock(1_000_000).build())).isEmpty();
        }
    }
}
