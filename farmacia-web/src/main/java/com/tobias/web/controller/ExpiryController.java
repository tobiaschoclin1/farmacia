package com.tobias.web.controller;

import com.tobias.util.DatabaseDialect;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.sql.DataSource;
import java.sql.*;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Lotes con stock por fecha de vencimiento. Las fechas límite se calculan en Java y se pasan como parámetro,
 * así la misma consulta sirve en PostgreSQL y en SQLite.
 */
@RestController
@RequestMapping("/api/vencimientos")
public class ExpiryController {

    private final DataSource dataSource;

    public ExpiryController(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @GetMapping
    public List<Map<String, Object>> getVencimientos(@RequestParam(defaultValue = "90") int dias) throws Exception {
        List<Map<String, Object>> items = new ArrayList<>();
        LocalDate hoy = LocalDate.now();
        int ventana = Math.max(0, Math.min(dias, 3650));

        String sql = """
            SELECT
                p.id,
                p.nombre,
                p.codigo_barra,
                l.id AS lote_id,
                l.fecha_lote,
                l.fecha_vencimiento,
                sl.cantidad_base AS cantidad
            FROM lotes l
            INNER JOIN productos p ON p.id = l.producto_id
            JOIN stock_lote sl ON sl.lote_id = l.id
            WHERE p.activo = ?
              AND l.fecha_vencimiento IS NOT NULL
              AND l.fecha_vencimiento <= ?
              AND sl.cantidad_base > 0
            ORDER BY l.fecha_vencimiento, p.nombre
            """;

        try (Connection c = dataSource.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setBoolean(1, true);
            DatabaseDialect.setDate(c, ps, 2, hoy.plusDays(ventana));

            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("productoId", rs.getInt("id"));
                    item.put("nombre", rs.getString("nombre"));
                    item.put("codigoBarra", rs.getString("codigo_barra"));
                    item.put("loteId", rs.getInt("lote_id"));
                    item.put("fechaLote", rs.getString("fecha_lote"));
                    item.put("fechaVencimiento", rs.getString("fecha_vencimiento"));
                    item.put("cantidad", rs.getInt("cantidad"));

                    try {
                        LocalDate fechaVto = LocalDate.parse(rs.getString("fecha_vencimiento").substring(0, 10));
                        long diasRestantes = ChronoUnit.DAYS.between(hoy, fechaVto);
                        item.put("diasRestantes", diasRestantes);
                        item.put("fechaFormateada", fechaVto.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")));
                        item.put("estado", estado(diasRestantes));
                    } catch (Exception ignored) {
                        item.put("diasRestantes", 0);
                        item.put("fechaFormateada", rs.getString("fecha_vencimiento"));
                        item.put("estado", "VENCIDO");
                    }
                    items.add(item);
                }
            }
        }
        return items;
    }

    static String estado(long diasRestantes) {
        if (diasRestantes < 0) return "VENCIDO";
        if (diasRestantes <= 7) return "VENCE_MUY_PRONTO";
        if (diasRestantes <= 30) return "VENCE_PRONTO";
        return "VENCE_FUTURO";
    }

    @GetMapping("/stats")
    public Map<String, Integer> getStats() throws Exception {
        Map<String, Integer> stats = new LinkedHashMap<>();
        LocalDate hoy = LocalDate.now();

        try (Connection c = dataSource.getConnection()) {
            stats.put("vencidos", contar(c, null, hoy.minusDays(1)));
            stats.put("vencen7dias", contar(c, hoy, hoy.plusDays(7)));
            stats.put("vencen30dias", contar(c, hoy, hoy.plusDays(30)));
        }
        return stats;
    }

    /** Lotes con stock cuyo vencimiento cae entre desde y hasta (inclusive; desde null = sin límite inferior). */
    private static int contar(Connection c, LocalDate desde, LocalDate hasta) throws SQLException {
        String sql = """
            SELECT COUNT(DISTINCT l.id)
            FROM lotes l
            JOIN stock_lote sl ON sl.lote_id = l.id
            INNER JOIN productos p ON p.id = l.producto_id
            WHERE p.activo = ?
              AND l.fecha_vencimiento IS NOT NULL
              AND sl.cantidad_base > 0
              AND l.fecha_vencimiento <= ?
            """ + (desde != null ? " AND l.fecha_vencimiento >= ?" : "");
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setBoolean(1, true);
            DatabaseDialect.setDate(c, ps, 2, hasta);
            if (desde != null) DatabaseDialect.setDate(c, ps, 3, desde);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }
}
