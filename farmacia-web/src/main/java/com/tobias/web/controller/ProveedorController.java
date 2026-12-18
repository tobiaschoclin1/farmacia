package com.tobias.web.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Proveedores activos (V9), para elegir el proveedor al registrar una entrada. */
@RestController
@RequestMapping("/api/proveedores")
public class ProveedorController {

  private final DataSource dataSource;

  public ProveedorController(DataSource dataSource) {
    this.dataSource = dataSource;
  }

  @GetMapping
  public ResponseEntity<List<Map<String, Object>>> listar() throws Exception {
    String sql = """
        SELECT p.id, p.nombre, a.dias_minimos_restantes, a.porcentaje_reintegro
        FROM proveedores p
        LEFT JOIN proveedor_acuerdo_devolucion a ON a.proveedor_id = p.id AND a.activo = ?
        WHERE p.activo = ?
        ORDER BY p.nombre
        """;
    List<Map<String, Object>> out = new ArrayList<>();
    try (Connection c = dataSource.getConnection();
         PreparedStatement ps = c.prepareStatement(sql)) {
      ps.setBoolean(1, true);
      ps.setBoolean(2, true);
      try (ResultSet rs = ps.executeQuery()) {
        while (rs.next()) {
          Map<String, Object> m = new LinkedHashMap<>();
          m.put("id", rs.getInt("id"));
          m.put("nombre", rs.getString("nombre"));
          Object dias = rs.getObject("dias_minimos_restantes");
          m.put("acuerdoDevolucion", dias != null);
          m.put("diasMinimosRestantes", dias != null ? rs.getInt("dias_minimos_restantes") : null);
          m.put("porcentajeReintegro", dias != null ? rs.getBigDecimal("porcentaje_reintegro") : null);
          out.add(m);
        }
      }
    }
    return ResponseEntity.ok(out);
  }
}
