package com.tobias.service;

import com.tobias.db.SqliteUsuariosLegacyFix;
import com.tobias.util.DatabaseDialect;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.DriverManager;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** Migraciones SQLite reales sobre una base temporal. */
class LiquidacionSqliteIntegrationTest extends LiquidacionServiceIntegrationTest {

  @TempDir
  static Path tmp;

  @BeforeAll
  static void migrar() throws Exception {
    DatabaseDialect.clearCache();
    String url = "jdbc:sqlite:" + tmp.resolve("farmacia-test.db");
    // Base nueva, como la de un desarrollador que arranca de cero (con el mismo callback que usa la app).
    Flyway.configure().dataSource(url, null, null).callbacks(new SqliteUsuariosLegacyFix())
        .locations("classpath:db/migration/sqlite").load().migrate();
    cp = () -> DriverManager.getConnection(url);
  }

  @AfterAll
  static void limpiar() {
    DatabaseDialect.clearCache();
  }

  @Override
  protected Object fecha(LocalDate d) {
    return d.toString();
  }

  @Override
  protected Object timestamp(LocalDateTime t) {
    return t.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
  }
}
