package com.tobias.service.liquidacion;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Datos de un lote que el agente evalúa.
 *
 * @param stockPrevioFefo stock (positivo) de lotes del mismo producto, aún no vencidos, que vencen antes
 *                        que este: por FEFO se venden primero y consumen demanda.
 * @param salidasVentana  suma de cantidad_base de movimientos SALIDA del producto en la ventana de demanda
 * @param costoUnitario   costo por unidad base; null si el lote no tiene costo cargado
 * @param acuerdo         acuerdo de devolución del proveedor del lote; null si no hay
 */
public record LoteCandidato(
    int loteId,
    int productoId,
    String productoNombre,
    LocalDate fechaVencimiento,
    int stockLote,
    int stockPrevioFefo,
    long salidasVentana,
    BigDecimal costoUnitario,
    Integer proveedorId,
    String proveedorNombre,
    AcuerdoDevolucion acuerdo) {

  /**
   * @param diasMinimosRestantes el proveedor acepta el lote si le quedan al menos estos días
   * @param porcentajeReintegro  porcentaje del costo que reintegra (0-100]
   */
  public record AcuerdoDevolucion(int diasMinimosRestantes, BigDecimal porcentajeReintegro) {}
}
