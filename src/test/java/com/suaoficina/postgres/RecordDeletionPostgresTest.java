package com.suaoficina.postgres;

import com.suaoficina.shared.RecordDeletionIntegrationTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

@ActiveProfiles(value = "postgres-test", inheritProfiles = false)
@Import(PostgresTestConfiguration.class)
class RecordDeletionPostgresTest extends RecordDeletionIntegrationTest {
}
