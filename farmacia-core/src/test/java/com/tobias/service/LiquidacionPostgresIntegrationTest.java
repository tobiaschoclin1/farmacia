package com.tobias.service;

import com.tobias.util.DatabaseDialect;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.sql.DriverManager;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Migraciones PostgreSQL reales. Solo corre si FARMACIA_TEST_PG_URL apunta a una base vacía y descartable,
 * p. ej. jdbc:postgresql://localhost:5432/farmacia_test?user=postgres. Borra todo el esquema antes de migrar.
 */
@EnabledIfEnvironmentVariable(named = "FARMACIA_TEST_PG_URL", matches = ".+")
class LiquidacionPostgresIntegrationTest extends LiquidacionServiceIntegrationTest {

  @BeforeAll
  static void migrar() {
    DatabaseDialect.clearCache();
    String url = System.getenv("FARMACIA_TEST_PG_URL");
    Flyway flyway = Flyway.configure().dataSource(url, null, null).cleanDisabled(false)
        .locations("classpath:db/migration/postgresql").load();
    flyway.clean();
    flyway.migrate();
    cp = () -> DriverManager.getConnection(url);
  }

  @AfterAll
  static void limpiar() {
    DatabaseDialect.clearCache();
  }

  @Override
  protected Object fecha(LocalDate d) {
    return d;
  }

  @Override
  protected Object timestamp(LocalDateTime t) {
    return t;
  }
}
