package com.suaoficina.postgres;

import com.suaoficina.payment.PaymentIntegrationTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

@ActiveProfiles(value = "postgres-test", inheritProfiles = false)
@Import(PostgresTestConfiguration.class)
class PaymentPostgresTest extends PaymentIntegrationTest {
}
