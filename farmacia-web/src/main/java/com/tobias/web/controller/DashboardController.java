package com.tobias.web.controller;

import com.tobias.util.DatabaseDialect;
import com.tobias.web.service.ConfiguracionService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.sql.DataSource;
import java.sql.*;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Datos del dashboard. Las fechas se calculan en Java y se pasan como parámetro para que las consultas
 * funcionen igual en PostgreSQL y en SQLite. La ventana de "próximos a vencer" sale de Configuración.
 */
@RestController
@RequestMapping("/api/dashboard")
public class DashboardController {

    private final DataSource dataSource;
    private final ConfiguracionService configuracion;

    public DashboardController(DataSource dataSource, ConfiguracionService configuracion) {
        this.dataSource = dataSource;
        this.configuracion = configuracion;
    }

    @GetMapping("/kpis")
    public Map<String, Object> getKPIs() throws Exception {
        Map<String, Object> kpis = new LinkedHashMap<>();
        int dias = configuracion.diasAlertaVencimiento();
        LocalDate hoy = LocalDate.now();

        try (Connection c = dataSource.getConnection()) {
            try (PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM productos WHERE activo = ?")) {
                ps.setBoolean(1, true);
                try (ResultSet rs = ps.executeQuery()) {
                    kpis.put("totalProductos", rs.next() ? rs.getInt(1) : 0);
                }
            }

            String sqlStock = """
                SELECT
                  SUM(CASE WHEN COALESCE(stock.total_base, 0) >= p.stock_minimo AND COALESCE(stock.total_base, 0) > 0 THEN 1 ELSE 0 END) AS en_stock,
                  SUM(CASE WHEN COALESCE(stock.total_base, 0) > 0 AND COALESCE(stock.total_base, 0) < p.stock_minimo THEN 1 ELSE 0 END) AS bajo_stock,
                  SUM(CASE WHEN COALESCE(stock.total_base, 0) <= 0 THEN 1 ELSE 0 END) AS sin_stock
                FROM productos p
                LEFT JOIN (
                  SELECT l.producto_id, SUM(sl.cantidad_base) AS total_base
                  FROM lotes l
                  JOIN stock_lote sl ON sl.lote_id = l.id
                  GROUP BY l.producto_id
                ) stock ON stock.producto_id = p.id
                WHERE p.activo = ?
                """;
            try (PreparedStatement ps = c.prepareStatement(sqlStock)) {
                ps.setBoolean(1, true);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        kpis.put("enStock", rs.getInt("en_stock"));
                        kpis.put("stockBajo", rs.getInt("bajo_stock"));
                        kpis.put("sinStock", rs.getInt("sin_stock"));
                    }
                }
            }

            String sqlVencer = """
                SELECT COUNT(DISTINCT l.producto_id)
                FROM lotes l
                INNER JOIN productos p ON p.id = l.producto_id
                JOIN stock_lote sl ON sl.lote_id = l.id
                WHERE p.activo = ?
                  AND sl.cantidad_base > 0
                  AND l.fecha_vencimiento IS NOT NULL
                  AND l.fecha_vencimiento >= ?
                  AND l.fecha_vencimiento <= ?
                """;
            try (PreparedStatement ps = c.prepareStatement(sqlVencer)) {
                ps.setBoolean(1, true);
                DatabaseDialect.setDate(c, ps, 2, hoy);
                DatabaseDialect.setDate(c, ps, 3, hoy.plusDays(dias));
                try (ResultSet rs = ps.executeQuery()) {
                    kpis.put("proxVencer", rs.next() ? rs.getInt(1) : 0);
                }
            }
        }
        kpis.put("diasAlerta", dias);
        kpis.put("alertaStockBajo", configuracion.alertaStockBajo());
        return kpis;
    }

    @GetMapping("/proximos-vencer")
    public List<Map<String, Object>> getProximosVencer() throws Exception {
        List<Map<String, Object>> items = new ArrayList<>();
        int dias = configuracion.diasAlertaVencimiento();
        LocalDate hoy = LocalDate.now();

        String sql = """
            SELECT p.nombre, l.fecha_vencimiento, sl.cantidad_base AS cantidad
            FROM lotes l
            INNER JOIN productos p ON p.id = l.producto_id
            JOIN stock_lote sl ON sl.lote_id = l.id
            WHERE p.activo = ?
              AND sl.cantidad_base > 0
              AND l.fecha_vencimiento IS NOT NULL
              AND l.fecha_vencimiento >= ?
              AND l.fecha_vencimiento <= ?
            ORDER BY l.fecha_vencimiento
            LIMIT 10
            """;

        try (Connection c = dataSource.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setBoolean(1, true);
            DatabaseDialect.setDate(c, ps, 2, hoy);
            DatabaseDialect.setDate(c, ps, 3, hoy.plusDays(dias));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Map<String, Object> item = new LinkedHashMap<>();
                    String fechaVto = rs.getString("fecha_vencimiento");
                    item.put("nombre", rs.getString("nombre"));
                    item.put("fechaVencimiento", fechaVto);
                    item.put("cantidad", rs.getInt("cantidad"));
                    try {
                        LocalDate fecha = LocalDate.parse(fechaVto.substring(0, 10));
                        item.put("diasRestantes", ChronoUnit.DAYS.between(hoy, fecha));
                        item.put("fechaFormateada", fecha.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")));
                    } catch (Exception ignored) {
                        item.put("diasRestantes", 0);
                        item.put("fechaFormateada", fechaVto);
                    }
                    items.add(item);
                }
            }
        }
        return items;
    }

    @GetMapping("/stock-bajo")
    public List<Map<String, Object>> getStockBajo() throws Exception {
        List<Map<String, Object>> items = new ArrayList<>();
        if (!configuracion.alertaStockBajo()) return items;

        // Subconsulta: en PostgreSQL no se puede usar el alias de un agregado en HAVING.
        String sql = """
            SELECT nombre, stock_minimo, cantidad_actual
            FROM (
              SELECT p.nombre, p.stock_minimo, COALESCE(SUM(sl.cantidad_base), 0) AS cantidad_actual
              FROM productos p
              LEFT JOIN lotes l ON l.producto_id = p.id
              LEFT JOIN stock_lote sl ON sl.lote_id = l.id
              WHERE p.activo = ?
              GROUP BY p.id, p.nombre, p.stock_minimo
            ) t
            WHERE cantidad_actual > 0 AND cantidad_actual < stock_minimo
            ORDER BY (cantidad_actual * 1.0 / stock_minimo)
            LIMIT 10
            """;

        try (Connection c = dataSource.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setBoolean(1, true);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Map<String, Object> item = new LinkedHashMap<>();
                    int minimo = rs.getInt("stock_minimo");
                    int actual = rs.getInt("cantidad_actual");
                    item.put("nombre", rs.getString("nombre"));
                    item.put("stockMinimo", minimo);
                    item.put("cantidadActual", actual);
                    item.put("porcentaje", minimo > 0 ? Math.round(actual * 100.0 / minimo) : 100);
                    items.add(item);
                }
            }
        }
        return items;
    }
}
