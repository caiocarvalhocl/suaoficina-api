package com.suaoficina.product;

import com.suaoficina.shared.RecordDeletionService;
import com.suaoficina.exception.GlobalExceptionHandler.ErrorResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import com.suaoficina.auth.AdminOrOperator;
import com.suaoficina.user.Role;
import com.suaoficina.user.User;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/products")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Products", description = "Product and stock management")
public class ProductController {
    private final ProductService productService;
    private final RecordDeletionService recordDeletionService;

    @GetMapping
    @Operation(summary = "List products",
            description = "stockSituation=LOW is the low-stock rule (active and stock at or below the minimum), "
                    + "ZERO is no stock and NORMAL is stock above the minimum; "
                    + "movementType, movementFrom and movementTo (yyyy-MM-dd, inclusive) keep the products "
                    + "with a stock movement of that type in that period, all of them together; "
                    + "sort accepts id, name, barcode, salePrice, stockQuantity, minimumStock, unit, active, "
                    + "createdAt and category.name")
    public ResponseEntity<Page<ProductResponse>> findAll(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) Boolean active,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) StockSituation stockSituation,
            @RequestParam(required = false) MovementType movementType,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate movementFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate movementTo,
            @PageableDefault(size = 20, sort = "name", direction = Sort.Direction.ASC) Pageable pageable,
            @AuthenticationPrincipal User currentUser) {
        ProductFilter filter = new ProductFilter(search, active, categoryId, stockSituation, movementType,
                movementFrom, movementTo);
        return ResponseEntity.ok(productService.findAll(filter, pageable).map(p -> visibleTo(currentUser, p)));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Find product by ID")
    public ResponseEntity<ProductResponse> findById(@PathVariable Long id, @AuthenticationPrincipal User currentUser) {
        return ResponseEntity.ok(visibleTo(currentUser, productService.findById(id)));
    }

    @GetMapping("/barcode/{barcode}")
    @Operation(summary = "Find product by barcode")
    public ResponseEntity<ProductResponse> findByBarcode(@PathVariable String barcode,
            @AuthenticationPrincipal User currentUser) {
        return ResponseEntity.ok(visibleTo(currentUser, productService.findByBarcode(barcode)));
    }

    @GetMapping("/low-stock")
    @Operation(summary = "List products with low stock")
    public ResponseEntity<List<ProductResponse>> findLowStock(@AuthenticationPrincipal User currentUser) {
        return ResponseEntity.ok(productService.findLowStock().stream().map(p -> visibleTo(currentUser, p)).toList());
    }

    @GetMapping("/low-stock/count")
    @Operation(summary = "Count products with low stock")
    public ResponseEntity<Map<String, Long>> countLowStock() {
        return ResponseEntity.ok(Map.of("count", productService.countLowStock()));
    }

    @PostMapping
    @AdminOrOperator
    @Operation(summary = "Create product")
    public ResponseEntity<ProductResponse> create(@Valid @RequestBody ProductRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(productService.create(request));
    }

    @PutMapping("/{id}")
    @AdminOrOperator
    @Operation(summary = "Update product")
    public ResponseEntity<ProductResponse> update(@PathVariable Long id, @Valid @RequestBody ProductRequest request) {
        return ResponseEntity.ok(productService.update(id, request));
    }

    @PatchMapping("/{id}/toggle-status")
    @AdminOrOperator
    @Operation(summary = "Toggle product status")
    public ResponseEntity<ProductResponse> toggleStatus(@PathVariable Long id) {
        return ResponseEntity.ok(productService.toggleStatus(id));
    }

    @PostMapping("/{id}/stock")
    @AdminOrOperator
    @Operation(summary = "Add stock movement")
    public ResponseEntity<StockMovementResponse> addStockMovement(
            @PathVariable Long id,
            @Valid @RequestBody StockMovementRequest request,
            @AuthenticationPrincipal User currentUser) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(productService.addStockMovement(id, request, currentUser));
    }

    @GetMapping("/{id}/stock/history")
    @Operation(summary = "Get stock movement history",
            description = "Newest first; sort accepts id, createdAt, type, quantity, previousQuantity and newQuantity")
    public ResponseEntity<Page<StockMovementResponse>> getStockHistory(
            @PathVariable Long id,
            @RequestParam(required = false) Long supplierId,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable,
            @AuthenticationPrincipal User currentUser) {
        if (supplierId != null && currentUser.getRole() == Role.MECANICO) {
            throw new org.springframework.security.access.AccessDeniedException("Acesso negado");
        }
        return ResponseEntity.ok(productService.getStockMovements(id, supplierId, pageable)
                .map(m -> currentUser.getRole() == Role.MECANICO ? m.withoutPurchaseDetails() : m));
    }

    private ProductResponse visibleTo(User user, ProductResponse product) {
        return user.getRole() == Role.MECANICO ? product.withoutCost() : product;
    }

    @DeleteMapping("/{id}")
    @AdminOrOperator
    @Operation(summary = "Delete product")
    @ApiResponse(responseCode = "204", description = "Product deleted")
    @ApiResponse(responseCode = "404", description = "Product not found", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "Deletion blocked", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        recordDeletionService.deleteProduct(id);
        return ResponseEntity.noContent().build();
    }
}
