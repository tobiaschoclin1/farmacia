package com.tobias.service;

import com.tobias.dao.LiquidacionDao;
import com.tobias.db.ConnectionProvider;
import com.tobias.model.AccionLiquidacion;
import com.tobias.model.EstadoPropuesta;
import com.tobias.model.LiquidacionPropuesta;
import com.tobias.service.liquidacion.LiquidacionParametros;
import org.junit.jupiter.api.*;

import java.math.BigDecimal;
import java.sql.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Aplica las migraciones reales (incluida V9) y corre el agente de punta a punta.
 * Verifica que aprobar/rechazar no toque stock. Subclases: SQLite (siempre) y PostgreSQL (opcional).
 */
abstract class LiquidacionServiceIntegrationTest {

  protected static ConnectionProvider cp;

  /** Cómo escribe fechas la base: texto ISO en SQLite, LocalDate en PostgreSQL. */
  protected abstract Object fecha(LocalDate d);

  protected abstract Object timestamp(LocalDateTime t);

  private static int insertar(Connection c, String sql, Object... params) throws SQLException {
    try (PreparedStatement ps = c.prepareStatement(sql, new String[]{"id"})) {
      for (int i = 0; i < params.length; i++) ps.setObject(i + 1, params[i]);
      ps.executeUpdate();
      try (ResultSet rs = ps.getGeneratedKeys()) { return rs.next() ? rs.getInt(1) : -1; }
    }
  }

  private static int scalar(Connection c, String sql, Object... params) throws SQLException {
    try (PreparedStatement ps = c.prepareStatement(sql)) {
      for (int i = 0; i < params.length; i++) ps.setObject(i + 1, params[i]);
      try (ResultSet rs = ps.executeQuery()) { rs.next(); return rs.getInt(1); }
    }
  }

  @Test
  void v9SembroProveedoresAcuerdosYCostos() throws Exception {
    try (Connection c = cp.get()) {
      assertEquals(4, scalar(c, "SELECT COUNT(*) FROM proveedores"));
      assertEquals(2, scalar(c, "SELECT COUNT(*) FROM proveedor_acuerdo_devolucion"));
      assertEquals(0, scalar(c, "SELECT COUNT(*) FROM lotes l JOIN productos p ON p.id = l.producto_id"
          + " WHERE p.codigo_barra NOT LIKE 'TEST-%' AND (l.costo_unitario IS NULL OR l.proveedor_id IS NULL)"));
      assertEquals(0, scalar(c, "SELECT COUNT(*) FROM lotes l JOIN productos p ON p.id = l.producto_id"
          + " WHERE p.codigo_barra NOT LIKE 'TEST-%' AND (l.costo_unitario < 50 OR l.costo_unitario > 5000)"));
    }
  }

  @Test
  void generaListaYApruebaSinTocarStock() throws Exception {
    LocalDate hoy = LocalDate.now();
    int productoId, loteId;
    try (Connection c = cp.get()) {
      productoId = insertar(c, "INSERT INTO productos (codigo_barra, nombre) VALUES (?, ?)", "TEST-LIQ-1", "Producto test liquidación");
      // Lote que vence en 20 días, 500 u, costo $10, sin proveedor
      loteId = insertar(c, "INSERT INTO lotes (producto_id, fecha_lote, fecha_vencimiento, costo_unitario) VALUES (?,?,?,?)",
          productoId, fecha(hoy.minusDays(100)), fecha(hoy.plusDays(20)), new BigDecimal("10.00"));
      // V5 de SQLite deja una fila huérfana en stock_lote (lote_id 30) que "adopta" el lote nuevo; se limpia acá.
      try (PreparedStatement ps = c.prepareStatement("DELETE FROM stock_lote WHERE lote_id = ?")) {
        ps.setInt(1, loteId);
        ps.executeUpdate();
      }
      insertar(c, "INSERT INTO stock_lote (lote_id, cantidad_base) VALUES (?, ?)", loteId, 500);
      // 180 u vendidas en la ventana (2 u/día) + una salida fuera de ventana que no cuenta
      Object ts = timestamp(LocalDateTime.now().minusDays(10).withNano(0));
      Object viejo = timestamp(LocalDateTime.now().minusDays(200).withNano(0));
      insertar(c, "INSERT INTO movimientos_stock (tipo, producto_id, lote_id, cantidad_base, fecha_hora) VALUES ('SALIDA',?,?,?,?)",
          productoId, loteId, 180, ts);
      insertar(c, "INSERT INTO movimientos_stock (tipo, producto_id, lote_id, cantidad_base, fecha_hora) VALUES ('SALIDA',?,?,?,?)",
          productoId, loteId, 9000, viejo);
    }

    int stockTotalAntes;
    try (Connection c = cp.get()) { stockTotalAntes = scalar(c, "SELECT SUM(cantidad_base) FROM stock_lote"); }

    LiquidacionService service = new LiquidacionService(new LiquidacionDao(cp), LiquidacionParametros.defaults());
    LiquidacionService.ResultadoGeneracion r = service.generarPropuestas(hoy);
    assertTrue(r.propuestasGuardadas() >= 1);

    List<LiquidacionPropuesta> pendientes = service.listarPendientes();
    LiquidacionPropuesta p = pendientes.stream().filter(x -> x.getLoteId() == loteId).findFirst().orElseThrow();
    assertEquals(new BigDecimal("2.0000"), p.getDemandaDiaria().setScale(4));
    assertEquals(40, p.getUnidadesVendibles());
    assertEquals(460, p.getUnidadesSobrantes());
    assertEquals(0, new BigDecimal("4600.00").compareTo(p.getValorSobrante()));
    assertEquals(AccionLiquidacion.PROMOCION, p.getAccion());
    assertEquals(hoy.plusDays(20), p.getFechaVencimiento());

    // Segunda corrida: actualiza la pendiente, no duplica
    service.generarPropuestas(hoy);
    try (Connection c = cp.get()) {
      assertEquals(1, scalar(c, "SELECT COUNT(*) FROM liquidacion_propuesta WHERE lote_id = ?", loteId));
    }

    LiquidacionPropuesta aprobada = service.aprobar(p.getId(), "admin@test");
    assertEquals(EstadoPropuesta.APROBADA, aprobada.getEstado());
    assertEquals("admin@test", aprobada.getResueltoPor());
    assertThrows(IllegalStateException.class, () -> service.rechazar(p.getId(), "admin@test"));

    try (Connection c = cp.get()) {
      assertEquals(500, scalar(c, "SELECT cantidad_base FROM stock_lote WHERE lote_id = ?", loteId), "el agente no toca stock");
      assertEquals(stockTotalAntes, scalar(c, "SELECT SUM(cantidad_base) FROM stock_lote"), "el agente no toca stock");
    }

    // Ya decidida: una nueva corrida no la reabre
    LiquidacionService.ResultadoGeneracion r2 = service.generarPropuestas(hoy);
    assertTrue(r2.omitidasPorDecisionPrevia() >= 1);
    assertTrue(service.listarPendientes().stream().noneMatch(x -> x.getLoteId() == loteId));
  }
}
