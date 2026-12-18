package com.tobias.dao;

import com.tobias.db.ConnectionProvider;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.LinkedHashMap;
import java.util.Map;

/** Pares clave/valor de la tabla configuracion (V10). */
public class ConfiguracionDao {

  private final ConnectionProvider connections;

  public ConfiguracionDao(ConnectionProvider connections) {
    this.connections = connections;
  }

  public Map<String, String> todas() throws Exception {
    Map<String, String> out = new LinkedHashMap<>();
    try (Connection c = connections.get();
         PreparedStatement ps = c.prepareStatement("SELECT clave, valor FROM configuracion ORDER BY clave");
         ResultSet rs = ps.executeQuery()) {
      while (rs.next()) out.put(rs.getString(1), rs.getString(2));
    }
    return out;
  }

  /** Guarda varios valores en una transacción (actualiza o inserta). */
  public void guardar(Map<String, String> valores) throws Exception {
    try (Connection c = connections.get()) {
      c.setAutoCommit(false);
      try {
        for (Map.Entry<String, String> e : valores.entrySet()) {
          int n;
          try (PreparedStatement ps = c.prepareStatement("UPDATE configuracion SET valor = ? WHERE clave = ?")) {
            ps.setString(1, e.getValue());
            ps.setString(2, e.getKey());
            n = ps.executeUpdate();
          }
          if (n == 0) {
            try (PreparedStatement ps = c.prepareStatement("INSERT INTO configuracion (clave, valor) VALUES (?, ?)")) {
              ps.setString(1, e.getKey());
              ps.setString(2, e.getValue());
              ps.executeUpdate();
            }
          }
        }
        c.commit();
      } catch (Exception ex) {
        c.rollback();
        throw ex;
      } finally {
        c.setAutoCommit(true);
      }
    }
  }
}
