package com.tobias.db;

import org.flywaydb.core.api.callback.Callback;
import org.flywaydb.core.api.callback.Context;
import org.flywaydb.core.api.callback.Event;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;

/**
 * En una base SQLite nueva, V1 crea "usuarios" con un esquema viejo (username/rol ADMIN|OPERADOR) y
 * V6 usa CREATE TABLE IF NOT EXISTS, así que el INSERT del admin falla por la columna email.
 * Antes de aplicar V6 en SQLite, si la tabla vieja no tiene email, se elimina (no tiene datos útiles:
 * ningún código usa ese esquema). No cambia el checksum de ninguna migración.
 */
public class SqliteUsuariosLegacyFix implements Callback {

  @Override
  public boolean supports(Event event, Context context) {
    return event == Event.BEFORE_EACH_MIGRATE;
  }

  @Override
  public boolean canHandleInTransaction(Event event, Context context) {
    return true;
  }

  @Override
  public void handle(Event event, Context context) {
    if (context.getMigrationInfo() == null || context.getMigrationInfo().getVersion() == null) return;
    if (!"6".equals(context.getMigrationInfo().getVersion().getVersion())) return;
    try {
      Connection c = context.getConnection();
      if (!c.getMetaData().getDatabaseProductName().toLowerCase().contains("sqlite")) return;
      boolean existe = false, tieneEmail = false;
      try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery("PRAGMA table_info(usuarios)")) {
        while (rs.next()) {
          existe = true;
          if ("email".equalsIgnoreCase(rs.getString("name"))) tieneEmail = true;
        }
      }
      if (existe && !tieneEmail) {
        try (Statement st = c.createStatement()) {
          st.execute("DROP TABLE usuarios");
        }
      }
    } catch (Exception e) {
      throw new IllegalStateException("No se pudo preparar la tabla usuarios para V6", e);
    }
  }

  @Override
  public String getCallbackName() {
    return "sqlite-usuarios-legacy-fix";
  }
}
