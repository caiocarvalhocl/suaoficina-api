package com.suaoficina.product;

import com.suaoficina.category.Category;
import com.suaoficina.category.CategoryRepository;
import com.suaoficina.exception.BusinessException;
import com.suaoficina.exception.InsufficientStockException;
import com.suaoficina.exception.ResourceNotFoundException;
import com.suaoficina.serviceorder.ServiceOrder;
import com.suaoficina.shared.DatePeriod;
import com.suaoficina.shared.SortableFields;
import com.suaoficina.user.User;
import com.suaoficina.supplier.Supplier;
import com.suaoficina.supplier.SupplierRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ProductService {
    private static final SortableFields SORTABLE_FIELDS = SortableFields.of("id", "name", "barcode", "salePrice",
            "stockQuantity", "minimumStock", "unit", "active", "createdAt", "category.name");
    private static final SortableFields MOVEMENT_SORTABLE_FIELDS = SortableFields.of("id", "createdAt", "type",
            "quantity", "previousQuantity", "newQuantity");

    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final StockMovementRepository stockMovementRepository;
    private final SupplierRepository supplierRepository;

    @Transactional(readOnly = true)
    public Page<ProductResponse> findAll(ProductFilter filter, Pageable pageable) {
        Pageable sortedPageable = SORTABLE_FIELDS.apply(pageable);
        DatePeriod movementPeriod = DatePeriod.of(filter.movementFrom(), filter.movementTo(), "movimentação");
        boolean filterByMovement = filter.movementType() != null || movementPeriod.start() != null
                || movementPeriod.endExclusive() != null;
        StockSituation situation = filter.stockSituation();
        String term = Objects.requireNonNullElse(filter.search(), "").trim();

        Page<Product> products = productRepository.search(term, filter.active(), filter.categoryId(),
                situation != null ? situation.name() : null, filterByMovement, filter.movementType(),
                movementPeriod.start(), movementPeriod.endExclusive(), sortedPageable);

        return products.map(ProductResponse::fromEntity);
    }

    @Transactional(readOnly = true)
    public ProductResponse findById(Long id) {
        return ProductResponse.fromEntity(productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Produto", id)));
    }

    @Transactional(readOnly = true)
    public ProductResponse findByBarcode(String barcode) {
        return ProductResponse.fromEntity(productRepository.findByBarcode(barcode)
                .orElseThrow(() -> new ResourceNotFoundException("Produto não encontrado com o código de barras: " + barcode)));
    }

    @Transactional(readOnly = true)
    public List<ProductResponse> findLowStock() {
        return productRepository.findLowStockProducts().stream()
                .map(ProductResponse::fromEntity)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public Long countLowStock() {
        return productRepository.countLowStockProducts();
    }

    @Transactional
    public ProductResponse create(ProductRequest request) {
        if (request.barcode() != null && !request.barcode().isBlank()
                && productRepository.existsByBarcode(request.barcode())) {
            throw new BusinessException("Já existe um produto com este código de barras");
        }

        Category category = null;
        if (request.categoryId() != null) {
            category = categoryRepository.findById(request.categoryId())
                    .orElseThrow(() -> new ResourceNotFoundException("Categoria não encontrada com id: " + request.categoryId()));
        }

        Product product = Product.builder()
                .name(request.name())
                .description(request.description())
                .barcode(request.barcode())
                .category(category)
                .costPrice(request.costPrice())
                .salePrice(request.salePrice())
                .stockQuantity(request.stockQuantity())
                .minimumStock(request.minimumStock() != null ? request.minimumStock() : 0)
                .unit(request.unit() != null ? request.unit() : "UN")
                .ncm(request.ncm())
                .cest(request.cest())
                .origin(request.origin())
                .cfop(request.cfop())
                .icmsCode(request.icmsCode())
                .pisCst(request.pisCst())
                .cofinsCst(request.cofinsCst())
                .commercialUnit(request.commercialUnit())
                .build();

        return ProductResponse.fromEntity(productRepository.save(product));
    }

    @Transactional
    public ProductResponse update(Long id, ProductRequest request) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Produto", id));

        if (request.barcode() != null && !request.barcode().isBlank()
                && !productRepository.findByBarcodeAndIdNot(request.barcode(), id).isEmpty()) {
            throw new BusinessException("Já existe um produto com este código de barras");
        }

        Category category = null;
        if (request.categoryId() != null) {
            category = categoryRepository.findById(request.categoryId())
                    .orElseThrow(() -> new ResourceNotFoundException("Categoria não encontrada com id: " + request.categoryId()));
        }

        product.setName(request.name());
        product.setDescription(request.description());
        product.setBarcode(request.barcode());
        product.setCategory(category);
        product.setCostPrice(request.costPrice());
        product.setSalePrice(request.salePrice());
        product.setMinimumStock(request.minimumStock() != null ? request.minimumStock() : 0);
        product.setUnit(request.unit() != null ? request.unit() : "UN");

        product.setNcm(request.ncm());
        product.setCest(request.cest());
        product.setOrigin(request.origin());
        product.setCfop(request.cfop());
        product.setIcmsCode(request.icmsCode());
        product.setPisCst(request.pisCst());
        product.setCofinsCst(request.cofinsCst());
        product.setCommercialUnit(request.commercialUnit());
        return ProductResponse.fromEntity(productRepository.save(product));
    }

    @Transactional
    public ProductResponse toggleStatus(Long id) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Produto", id));
        product.setActive(!product.getActive());
        return ProductResponse.fromEntity(productRepository.save(product));
    }


    @Transactional
    public StockMovementResponse addStockMovement(Long productId, StockMovementRequest request, User currentUser) {
        return addStockMovement(productId, request, currentUser, null);
    }

    @Transactional
    public StockMovementResponse addStockMovement(Long productId, StockMovementRequest request, User currentUser,
            ServiceOrder serviceOrder) {
        if (request.type() != MovementType.IN && (request.supplierId() != null || request.unitCost() != null || request.invoiceNumber() != null)) {
            throw new BusinessException("Fornecedor, custo e documento só valem em entradas");
        }
        Supplier supplier = null;
        if (request.supplierId() != null) {
            supplier = supplierRepository.findByIdWithLock(request.supplierId())
                    .orElseThrow(() -> new ResourceNotFoundException("Fornecedor", request.supplierId()));
            if (!supplier.getActive()) {
                throw new BusinessException("Fornecedor inativo");
            }
        }
        if (request.type() != MovementType.ADJUSTMENT && request.quantity() == 0) {
            throw new BusinessException("Quantidade deve ser maior que zero");
        }

        Product product = productRepository.findByIdWithLock(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Produto", productId));

        int previousQty = product.getStockQuantity();
        int newQty;

        try {
            switch (request.type()) {
                case IN:
                    newQty = Math.addExact(previousQty, request.quantity());
                    break;
                case OUT:
                    if (previousQty < request.quantity()) {
                        throw new InsufficientStockException(previousQty);
                    }
                    newQty = Math.subtractExact(previousQty, request.quantity());
                    break;
                case ADJUSTMENT:
                    newQty = request.quantity();
                    break;
                default:
                    throw new BusinessException("Tipo de movimentação inválido");
            }
        } catch (ArithmeticException ex) {
            throw new BusinessException("Quantidade resultante excede o limite permitido");
        }

        BigDecimal costBefore = product.getCostPrice();
        if (request.type() == MovementType.IN && request.unitCost() != null && request.quantity() > 0) {
            BigDecimal previous = BigDecimal.valueOf(Math.max(previousQty, 0));
            BigDecimal quantity = BigDecimal.valueOf(request.quantity());
            BigDecimal currentCost = Objects.requireNonNullElse(costBefore, request.unitCost());
            product.setCostPrice(previous.multiply(currentCost).add(quantity.multiply(request.unitCost()))
                    .divide(previous.add(quantity), 2, RoundingMode.HALF_UP));
        }

        StockMovement movement = StockMovement.builder()
                .product(product)
                .type(request.type())
                .quantity(request.quantity())
                .previousQuantity(previousQty)
                .newQuantity(newQty)
                .reason(request.reason())
                .user(currentUser)
                .serviceOrder(serviceOrder)
                .supplier(supplier)
                .unitCost(request.unitCost())
                .costPriceBefore(costBefore)
                .costPriceAfter(product.getCostPrice())
                .invoiceNumber(request.invoiceNumber())
                .build();

        product.setStockQuantity(newQty);
        productRepository.save(product);

        return StockMovementResponse.fromEntity(stockMovementRepository.save(movement));
    }

    @Transactional(readOnly = true)
    public Page<StockMovementResponse> getStockMovements(Long productId, Long supplierId, Pageable pageable) {
        if (supplierId == null) {
            return getStockMovements(productId, pageable);
        }
        return stockMovementRepository.findByProductIdAndSupplierId(productId, supplierId, MOVEMENT_SORTABLE_FIELDS.apply(pageable))
                .map(StockMovementResponse::fromEntity);
    }

    @Transactional(readOnly = true)
    public Page<StockMovementResponse> getStockMovements(Long productId, Pageable pageable) {
        return stockMovementRepository.findByProductId(productId, MOVEMENT_SORTABLE_FIELDS.apply(pageable))
                .map(StockMovementResponse::fromEntity);
    }
}
