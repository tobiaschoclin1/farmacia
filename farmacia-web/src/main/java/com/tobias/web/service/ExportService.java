package com.tobias.web.service;

import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;

/** Exporta los datos principales a un libro Excel (una hoja por tabla). */
@Service
public class ExportService {

  private final DataSource dataSource;

  public ExportService(DataSource dataSource) {
    this.dataSource = dataSource;
  }

  public byte[] exportarTodo() throws Exception {
    try (Workbook wb = new XSSFWorkbook(); Connection c = dataSource.getConnection();
         ByteArrayOutputStream out = new ByteArrayOutputStream()) {
      CellStyle header = wb.createCellStyle();
      Font bold = wb.createFont();
      bold.setBold(true);
      header.setFont(bold);

      hoja(wb, header, c, "Productos", """
          SELECT p.codigo_barra AS "Código", p.nombre AS "Nombre", p.unidad_base AS "Unidad",
                 p.unidades_por_caja AS "Unidades por caja", p.stock_minimo AS "Stock mínimo",
                 COALESCE((SELECT SUM(sl.cantidad_base) FROM lotes l JOIN stock_lote sl ON sl.lote_id = l.id
                           WHERE l.producto_id = p.id), 0) AS "Stock actual"
          FROM productos p WHERE p.activo = ? ORDER BY p.nombre
          """, true);
      hoja(wb, header, c, "Lotes", """
          SELECT p.nombre AS "Producto", l.id AS "Lote", l.fecha_lote AS "Fecha de lote",
                 l.fecha_vencimiento AS "Vencimiento", COALESCE(sl.cantidad_base, 0) AS "Stock",
                 l.costo_unitario AS "Costo unitario", pr.nombre AS "Proveedor"
          FROM lotes l JOIN productos p ON p.id = l.producto_id
          LEFT JOIN stock_lote sl ON sl.lote_id = l.id
          LEFT JOIN proveedores pr ON pr.id = l.proveedor_id
          ORDER BY p.nombre, l.fecha_vencimiento
          """);
      hoja(wb, header, c, "Movimientos", """
          SELECT m.fecha_hora AS "Fecha", m.tipo AS "Tipo", p.nombre AS "Producto", m.lote_id AS "Lote",
                 m.cantidad_base AS "Cantidad", m.motivo AS "Motivo", m.usuario AS "Usuario"
          FROM movimientos_stock m LEFT JOIN productos p ON p.id = m.producto_id
          ORDER BY m.fecha_hora DESC
          """);
      hoja(wb, header, c, "Proveedores", """
          SELECT pr.nombre AS "Proveedor", pr.cuit AS "CUIT", pr.email AS "Email",
                 a.dias_minimos_restantes AS "Devolución: días mínimos", a.porcentaje_reintegro AS "Devolución: % reintegro"
          FROM proveedores pr LEFT JOIN proveedor_acuerdo_devolucion a ON a.proveedor_id = pr.id
          ORDER BY pr.nombre
          """);
      wb.write(out);
      return out.toByteArray();
    }
  }

  private static void hoja(Workbook wb, CellStyle header, Connection c, String nombre, String sql, Object... params)
      throws Exception {
    Sheet sheet = wb.createSheet(nombre);
    try (PreparedStatement ps = c.prepareStatement(sql)) {
      for (int i = 0; i < params.length; i++) ps.setObject(i + 1, params[i]);
      try (ResultSet rs = ps.executeQuery()) {
        ResultSetMetaData md = rs.getMetaData();
        int cols = md.getColumnCount();
        Row h = sheet.createRow(0);
        for (int i = 1; i <= cols; i++) {
          Cell cell = h.createCell(i - 1);
          cell.setCellValue(md.getColumnLabel(i));
          cell.setCellStyle(header);
        }
        int r = 1;
        while (rs.next()) {
          Row row = sheet.createRow(r++);
          for (int i = 1; i <= cols; i++) {
            Object v = rs.getObject(i);
            Cell cell = row.createCell(i - 1);
            if (v == null) continue;
            if (v instanceof Number n && !(v instanceof BigDecimal)) cell.setCellValue(n.doubleValue());
            else if (v instanceof BigDecimal bd) cell.setCellValue(bd.doubleValue());
            else cell.setCellValue(v.toString());
          }
        }
        // Ancho fijo: autoSizeColumn necesita fuentes del sistema, que el servidor puede no tener.
        for (int i = 0; i < cols; i++) sheet.setColumnWidth(i, 22 * 256);
      }
    }
  }
}
