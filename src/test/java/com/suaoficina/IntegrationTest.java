package com.suaoficina;

import com.suaoficina.auth.JwtService;
import com.suaoficina.category.CategoryRepository;
import com.suaoficina.client.ClientRepository;
import com.suaoficina.payment.PaymentRepository;
import com.suaoficina.product.ProductRepository;
import com.suaoficina.product.StockMovementRepository;
import com.suaoficina.serviceorder.ServiceOrderCancellationRequestRepository;
import com.suaoficina.serviceorder.ServiceOrderDecisionRepository;
import com.suaoficina.serviceorder.ServiceOrderRepository;
import com.suaoficina.user.Role;
import com.suaoficina.user.User;
import com.suaoficina.user.UserRepository;
import com.suaoficina.vehicle.VehicleRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public abstract class IntegrationTest {

    protected static final String PASSWORD = "secret123";

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected ObjectMapper objectMapper;

    @Autowired
    protected JwtService jwtService;

    @Autowired
    protected com.suaoficina.auth.AuthService authService;

    @Autowired
    protected com.suaoficina.auth.RefreshTokenRepository refreshTokenRepository;

    @Autowired
    protected PasswordEncoder passwordEncoder;

    @Autowired
    protected UserRepository userRepository;

    @Autowired
    protected ClientRepository clientRepository;

    @Autowired
    protected VehicleRepository vehicleRepository;

    @Autowired
    protected CategoryRepository categoryRepository;

    @Autowired
    protected ProductRepository productRepository;

    @Autowired
    protected StockMovementRepository stockMovementRepository;

    @Autowired
    protected com.suaoficina.sale.SaleRepository saleRepository;

    @Autowired
    protected ServiceOrderRepository serviceOrderRepository;

    @Autowired
    protected ServiceOrderDecisionRepository serviceOrderDecisionRepository;

    @Autowired
    protected ServiceOrderCancellationRequestRepository cancellationRequestRepository;

    @Autowired
    protected PaymentRepository paymentRepository;

    @Autowired
    protected com.suaoficina.payable.PayableRepository payableRepository;

    @Autowired
    protected com.suaoficina.payment.PaymentReversalRequestRepository reversalRequestRepository;

    @Autowired
    protected com.suaoficina.auth.PasswordResetTokenRepository passwordResetTokenRepository;

    @Autowired
    protected com.suaoficina.auth.TotpRecoveryCodeRepository recoveryCodes;

    @Autowired
    protected com.suaoficina.audit.AuditEventRepository auditEvents;

    @Autowired
    protected com.suaoficina.serviceorder.QuoteLinkRepository quoteLinks;

    @Autowired
    protected com.suaoficina.serviceorder.ServiceOrderNotificationRepository notifications;

    @Autowired
    protected com.suaoficina.fiscal.FiscalDocumentRepository fiscalDocuments;

    @Autowired
    protected com.suaoficina.fiscal.FiscalSequenceRepository fiscalSequences;

    @Autowired
    protected com.suaoficina.supplier.SupplierRepository supplierRepository;

    @Autowired
    protected com.suaoficina.servicecatalog.ServiceCatalogItemRepository serviceCatalogItemRepository;

    protected User admin;

    @BeforeEach
    void resetDatabase() {
        cleanDatabase();
        admin = createUser("admin@test.com", Role.ADMIN);
    }

    @AfterEach
    void cleanDatabase() {
        fiscalDocuments.deleteAll();
        fiscalSequences.deleteAll();
        quoteLinks.deleteAll();
        notifications.deleteAll();
        reversalRequestRepository.deleteAll();
        paymentRepository.deleteAll();
        payableRepository.deleteAll();
        cancellationRequestRepository.deleteAll();
        serviceOrderDecisionRepository.deleteAll();
        stockMovementRepository.deleteAll();
        saleRepository.deleteAll();
        serviceOrderRepository.deleteAll();
        supplierRepository.deleteAll();
        serviceCatalogItemRepository.deleteAll();
        productRepository.deleteAll();
        categoryRepository.deleteAll();
        vehicleRepository.deleteAll();
        clientRepository.deleteAll();
        passwordResetTokenRepository.deleteAll();
        refreshTokenRepository.deleteAll();
        recoveryCodes.deleteAll();
        userRepository.deleteAll();
        auditEvents.deleteAll();
    }

    protected org.springframework.test.web.servlet.ResultActions performAsync(
            MockHttpServletRequestBuilder request) throws Exception {
        var result = mockMvc.perform(request);
        if (result.andReturn().getRequest().isAsyncStarted()) {
            return mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                    .asyncDispatch(result.andReturn()));
        }
        return result;
    }

    protected User createUser(String email, Role role) {
        return userRepository.save(User.builder()
                .name(email)
                .email(email)
                .passwordHash(passwordEncoder.encode(PASSWORD))
                .role(role)
                .active(true)
                .build());
    }

    protected String bearer(User user) {
        return "Bearer " + jwtService.generateToken(user);
    }

    protected MockHttpServletRequestBuilder authorized(MockHttpServletRequestBuilder request) {
        return request.header("Authorization", bearer(admin));
    }
}
