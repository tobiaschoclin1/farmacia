package com.tobias.service;

import com.tobias.util.DatabaseDialect;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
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
    // Problema previo del repo: en una base SQLite nueva, V6 falla porque V1 ya creó "usuarios" con otro
    // esquema y V6 usa CREATE TABLE IF NOT EXISTS. Se migra hasta V5, se quita esa tabla vieja y se sigue.
    Flyway.configure().dataSource(url, null, null).target("5")
        .locations("classpath:db/migration/sqlite").load().migrate();
    try (Connection c = DriverManager.getConnection(url); Statement st = c.createStatement()) {
      st.execute("DROP TABLE IF EXISTS usuarios");
    }
    Flyway.configure().dataSource(url, null, null)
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
