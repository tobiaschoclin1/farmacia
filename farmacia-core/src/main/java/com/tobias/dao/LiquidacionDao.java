package com.tobias.dao;

import com.tobias.db.ConnectionProvider;
import com.tobias.model.AccionLiquidacion;
import com.tobias.model.EstadoPropuesta;
import com.tobias.model.LiquidacionPropuesta;
import com.tobias.service.liquidacion.LoteCandidato;
import com.tobias.util.DatabaseDialect;

import java.math.BigDecimal;
import java.sql.*;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Acceso a datos del agente de liquidación. Compatible con PostgreSQL y SQLite:
 * las fechas de lotes se leen y filtran en Java porque en SQLite pueden estar guardadas como texto ISO
 * o como milisegundos (según cómo las escribió el driver).
 */
public class LiquidacionDao {

  private static final DateTimeFormatter SQLITE_TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

  private final ConnectionProvider connections;

  public LiquidacionDao(ConnectionProvider connections) {
    this.connections = connections;
  }

  /** Fila cruda de un lote con stock positivo. */
  public record LoteConStock(int loteId, int productoId, String productoNombre, LocalDate fechaVencimiento,
                             int cantidad, BigDecimal costoUnitario, Integer proveedorId, String proveedorNombre,
                             Integer acuerdoDiasMinimos, BigDecimal acuerdoPorcentaje) {}

  /**
   * Todos los lotes con stock > 0 y vencimiento cargado, de productos activos.
   * stock_lote se suma por lote: en SQLite no hay UNIQUE(lote_id) y puede haber más de una fila.
   */
  public List<LoteConStock> lotesConStock() throws Exception {
    String sql = """
        SELECT l.id AS lote_id, l.producto_id, p.nombre, l.fecha_vencimiento, sl.cantidad_base,
               l.costo_unitario, l.proveedor_id, pr.nombre AS proveedor_nombre,
               a.dias_minimos_restantes, a.porcentaje_reintegro
        FROM lotes l
        JOIN productos p ON p.id = l.producto_id
        JOIN (SELECT lote_id, SUM(cantidad_base) AS cantidad_base FROM stock_lote GROUP BY lote_id) sl
          ON sl.lote_id = l.id
        LEFT JOIN proveedores pr ON pr.id = l.proveedor_id
        LEFT JOIN proveedor_acuerdo_devolucion a ON a.proveedor_id = l.proveedor_id AND a.activo = ?
        WHERE p.activo = ? AND sl.cantidad_base > 0 AND l.fecha_vencimiento IS NOT NULL
        """;
    List<LoteConStock> out = new ArrayList<>();
    try (Connection c = connections.get(); PreparedStatement ps = c.prepareStatement(sql)) {
      ps.setBoolean(1, true);
      ps.setBoolean(2, true);
      try (ResultSet rs = ps.executeQuery()) {
        while (rs.next()) {
          LocalDate venc = leerFecha(rs.getObject("fecha_vencimiento"));
          if (venc == null) continue;
          int dias = rs.getInt("dias_minimos_restantes");
          Integer diasMin = rs.wasNull() ? null : dias;
          int prov = rs.getInt("proveedor_id");
          Integer provId = rs.wasNull() ? null : prov;
          out.add(new LoteConStock(rs.getInt("lote_id"), rs.getInt("producto_id"), rs.getString("nombre"), venc,
              rs.getInt("cantidad_base"), rs.getBigDecimal("costo_unitario"), provId,
              rs.getString("proveedor_nombre"), diasMin, rs.getBigDecimal("porcentaje_reintegro")));
        }
      }
    }
    return out;
  }

  /** Suma de cantidad_base de movimientos SALIDA por producto desde la fecha dada (inclusive). */
  public Map<Integer, Long> salidasPorProductoDesde(LocalDate desde) throws Exception {
    String sql = """
        SELECT COALESCE(m.producto_id, l.producto_id) AS pid, SUM(m.cantidad_base) AS total
        FROM movimientos_stock m
        LEFT JOIN lotes l ON l.id = m.lote_id
        WHERE m.tipo = 'SALIDA' AND m.fecha_hora >= ?
        GROUP BY COALESCE(m.producto_id, l.producto_id)
        """;
    Map<Integer, Long> out = new HashMap<>();
    try (Connection c = connections.get(); PreparedStatement ps = c.prepareStatement(sql)) {
      setTimestamp(c, ps, 1, desde.atStartOfDay());
      try (ResultSet rs = ps.executeQuery()) {
        while (rs.next()) {
          int pid = rs.getInt("pid");
          if (!rs.wasNull()) out.put(pid, rs.getLong("total"));
        }
      }
    }
    return out;
  }

  /**
   * Inserta la propuesta, o actualiza la PENDIENTE existente del mismo lote.
   * Si el lote ya tiene una propuesta APROBADA, RECHAZADA o EJECUTADA, no hace nada: decidió una persona.
   *
   * @return true si insertó o actualizó
   */
  public boolean guardar(LiquidacionPropuesta p, LocalDateTime ahora) throws Exception {
    try (Connection c = connections.get()) {
      Integer pendienteId = null;
      boolean resuelta = false;
      try (PreparedStatement ps = c.prepareStatement("SELECT id, estado FROM liquidacion_propuesta WHERE lote_id = ?")) {
        ps.setInt(1, p.getLoteId());
        try (ResultSet rs = ps.executeQuery()) {
          while (rs.next()) {
            if (EstadoPropuesta.PENDIENTE.name().equals(rs.getString("estado"))) pendienteId = rs.getInt("id");
            else resuelta = true;
          }
        }
      }
      if (resuelta) return false;

      String cols = "producto_id, fecha_vencimiento, dias_para_vencer, stock_lote, demanda_diaria, unidades_vendibles,"
          + " unidades_sobrantes, costo_unitario, valor_sobrante, accion, detalle_accion, plan_promocion, proveedor_id, motivo,"
          + " perdida_evitada";
      String sql = pendienteId == null
          ? "INSERT INTO liquidacion_propuesta (" + cols + ", fecha_generacion, lote_id, estado)"
            + " VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,'PENDIENTE')"
          : "UPDATE liquidacion_propuesta SET producto_id=?, fecha_vencimiento=?, dias_para_vencer=?, stock_lote=?,"
            + " demanda_diaria=?, unidades_vendibles=?, unidades_sobrantes=?, costo_unitario=?, valor_sobrante=?,"
            + " accion=?, detalle_accion=?, plan_promocion=?, proveedor_id=?, motivo=?, perdida_evitada=?,"
            + " fecha_generacion=? WHERE id=?";
      try (PreparedStatement ps = c.prepareStatement(sql)) {
        int i = 1;
        ps.setInt(i++, p.getProductoId());
        setDate(c, ps, i++, p.getFechaVencimiento());
        ps.setInt(i++, p.getDiasParaVencer());
        ps.setInt(i++, p.getStockLote());
        ps.setBigDecimal(i++, p.getDemandaDiaria());
        ps.setInt(i++, p.getUnidadesVendibles());
        ps.setInt(i++, p.getUnidadesSobrantes());
        setDecimal(ps, i++, p.getCostoUnitario());
        setDecimal(ps, i++, p.getValorSobrante());
        ps.setString(i++, p.getAccion().name());
        ps.setString(i++, p.getDetalleAccion());
        ps.setString(i++, p.getPlanPromocion());
        if (p.getProveedorId() == null) ps.setNull(i++, Types.INTEGER); else ps.setInt(i++, p.getProveedorId());
        ps.setString(i++, p.getMotivo());
        setDecimal(ps, i++, p.getPerdidaEvitada());
        setTimestamp(c, ps, i++, ahora);
        ps.setInt(i, pendienteId == null ? p.getLoteId() : pendienteId);
        ps.executeUpdate();
      }
      return true;
    }
  }

  /**
   * Propuestas en un estado. Pendientes: las más urgentes primero.
   * Resueltas: las más recientes primero, hasta 200.
   */
  public List<LiquidacionPropuesta> listarPorEstado(EstadoPropuesta estado) throws Exception {
    String orden = estado == EstadoPropuesta.PENDIENTE
        ? "ORDER BY lp.dias_para_vencer, lp.id"
        : "ORDER BY lp.fecha_resolucion DESC, lp.id DESC LIMIT 200";
    String sql = """
        SELECT lp.*, p.nombre AS producto_nombre, pr.nombre AS proveedor_nombre
        FROM liquidacion_propuesta lp
        JOIN productos p ON p.id = lp.producto_id
        LEFT JOIN proveedores pr ON pr.id = lp.proveedor_id
        WHERE lp.estado = ?
        """ + orden;
    List<LiquidacionPropuesta> out = new ArrayList<>();
    try (Connection c = connections.get(); PreparedStatement ps = c.prepareStatement(sql)) {
      ps.setString(1, estado.name());
      try (ResultSet rs = ps.executeQuery()) {
        while (rs.next()) out.add(map(rs));
      }
    }
    return out;
  }

  public Optional<LiquidacionPropuesta> buscarPorId(int id) throws Exception {
    String sql = """
        SELECT lp.*, p.nombre AS producto_nombre, pr.nombre AS proveedor_nombre
        FROM liquidacion_propuesta lp
        JOIN productos p ON p.id = lp.producto_id
        LEFT JOIN proveedores pr ON pr.id = lp.proveedor_id
        WHERE lp.id = ?
        """;
    try (Connection c = connections.get(); PreparedStatement ps = c.prepareStatement(sql)) {
      ps.setInt(1, id);
      try (ResultSet rs = ps.executeQuery()) {
        return rs.next() ? Optional.of(map(rs)) : Optional.empty();
      }
    }
  }

  /**
   * Cambia el estado solo si la propuesta sigue en el estado esperado (evita carreras entre dos admins).
   * No toca stock ni precios.
   *
   * @return true si se actualizó
   */
  public boolean cambiarEstado(int id, EstadoPropuesta desde, EstadoPropuesta hacia, String usuario,
                               LocalDateTime ahora) throws Exception {
    String sql = "UPDATE liquidacion_propuesta SET estado = ?, resuelto_por = ?, fecha_resolucion = ?"
        + " WHERE id = ? AND estado = ?";
    try (Connection c = connections.get(); PreparedStatement ps = c.prepareStatement(sql)) {
      ps.setString(1, hacia.name());
      ps.setString(2, usuario);
      setTimestamp(c, ps, 3, ahora);
      ps.setInt(4, id);
      ps.setString(5, desde.name());
      return ps.executeUpdate() == 1;
    }
  }

  /** Cantidad de propuestas por estado. */
  public Map<EstadoPropuesta, Integer> contarPorEstado() throws Exception {
    Map<EstadoPropuesta, Integer> out = new EnumMap<>(EstadoPropuesta.class);
    for (EstadoPropuesta e : EstadoPropuesta.values()) out.put(e, 0);
    try (Connection c = connections.get(); Statement st = c.createStatement();
         ResultSet rs = st.executeQuery("SELECT estado, COUNT(*) AS n FROM liquidacion_propuesta GROUP BY estado")) {
      while (rs.next()) out.put(EstadoPropuesta.valueOf(rs.getString("estado")), rs.getInt("n"));
    }
    return out;
  }

  /** Fecha/hora de la última generación registrada (texto tal como lo guarda la base), o null. */
  public String ultimaGeneracion() throws Exception {
    try (Connection c = connections.get(); Statement st = c.createStatement();
         ResultSet rs = st.executeQuery("SELECT MAX(fecha_generacion) FROM liquidacion_propuesta")) {
      return rs.next() ? rs.getString(1) : null;
    }
  }

  // ------------------------------------------------------------------ helpers

  private static LiquidacionPropuesta map(ResultSet rs) throws SQLException {
    LiquidacionPropuesta p = new LiquidacionPropuesta();
    p.setId(rs.getInt("id"));
    p.setLoteId(rs.getInt("lote_id"));
    p.setProductoId(rs.getInt("producto_id"));
    p.setProductoNombre(rs.getString("producto_nombre"));
    p.setFechaGeneracion(rs.getString("fecha_generacion"));
    p.setFechaVencimiento(leerFecha(rs.getObject("fecha_vencimiento")));
    p.setDiasParaVencer(rs.getInt("dias_para_vencer"));
    p.setStockLote(rs.getInt("stock_lote"));
    p.setDemandaDiaria(rs.getBigDecimal("demanda_diaria"));
    p.setUnidadesVendibles(rs.getInt("unidades_vendibles"));
    p.setUnidadesSobrantes(rs.getInt("unidades_sobrantes"));
    p.setCostoUnitario(rs.getBigDecimal("costo_unitario"));
    p.setValorSobrante(rs.getBigDecimal("valor_sobrante"));
    p.setAccion(AccionLiquidacion.valueOf(rs.getString("accion")));
    p.setDetalleAccion(rs.getString("detalle_accion"));
    p.setPlanPromocion(rs.getString("plan_promocion"));
    int prov = rs.getInt("proveedor_id");
    p.setProveedorId(rs.wasNull() ? null : prov);
    p.setProveedorNombre(rs.getString("proveedor_nombre"));
    p.setMotivo(rs.getString("motivo"));
    p.setPerdidaEvitada(rs.getBigDecimal("perdida_evitada"));
    p.setEstado(EstadoPropuesta.valueOf(rs.getString("estado")));
    p.setResueltoPor(rs.getString("resuelto_por"));
    p.setFechaResolucion(rs.getString("fecha_resolucion"));
    return p;
  }

  /** Lee una fecha guardada como DATE, texto ISO (yyyy-MM-dd...) o milisegundos (SQLite). */
  static LocalDate leerFecha(Object v) {
    if (v == null) return null;
    if (v instanceof java.sql.Date d) return d.toLocalDate();
    if (v instanceof java.sql.Timestamp t) return t.toLocalDateTime().toLocalDate();
    if (v instanceof LocalDate d) return d;
    if (v instanceof Number n) return Instant.ofEpochMilli(n.longValue()).atZone(ZoneId.systemDefault()).toLocalDate();
    String s = v.toString().trim();
    if (s.isEmpty()) return null;
    if (s.chars().allMatch(Character::isDigit)) {
      return Instant.ofEpochMilli(Long.parseLong(s)).atZone(ZoneId.systemDefault()).toLocalDate();
    }
    return LocalDate.parse(s.length() >= 10 ? s.substring(0, 10) : s);
  }

  private static boolean isSqlite(Connection c) {
    return DatabaseDialect.detect(c) == DatabaseDialect.DatabaseType.SQLITE;
  }

  private static void setDate(Connection c, PreparedStatement ps, int i, LocalDate d) throws SQLException {
    if (isSqlite(c)) ps.setString(i, d.toString());
    else ps.setObject(i, d);
  }

  private static void setTimestamp(Connection c, PreparedStatement ps, int i, LocalDateTime t) throws SQLException {
    LocalDateTime seg = t.withNano(0);
    if (isSqlite(c)) ps.setString(i, seg.format(SQLITE_TS));
    else ps.setObject(i, seg);
  }

  private static void setDecimal(PreparedStatement ps, int i, BigDecimal v) throws SQLException {
    if (v == null) ps.setNull(i, Types.NUMERIC); else ps.setBigDecimal(i, v);
  }
}
