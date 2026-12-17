package com.tobias.service.liquidacion;

import java.util.List;

/**
 * Parámetros del agente de liquidación.
 *
 * @param diasHorizonte        lotes que vencen dentro de estos días (incluye ya vencidos con stock)
 * @param ventanaDemandaDias   días hacia atrás de movimientos SALIDA para estimar demanda
 * @param tramosPromocion      descuentos escalonados, de menor a mayor, aplicados en tramos iguales
 *                             del tiempo que le queda al lote
 */
public record LiquidacionParametros(int diasHorizonte, int ventanaDemandaDias, List<TramoPromocion> tramosPromocion) {

  /**
   * Un escalón de la promoción.
   *
   * @param descuento         fracción de descuento (0.15 = 15 %)
   * @param multiplicadorVenta factor estimado sobre la demanda base mientras rige el descuento
   */
  public record TramoPromocion(double descuento, double multiplicadorVenta) {
    public TramoPromocion {
      if (descuento <= 0 || descuento >= 1) throw new IllegalArgumentException("descuento debe estar en (0,1)");
      if (multiplicadorVenta < 1) throw new IllegalArgumentException("multiplicadorVenta debe ser >= 1");
    }
  }

  public static final List<TramoPromocion> TRAMOS_DEFAULT = List.of(
      new TramoPromocion(0.15, 1.3),
      new TramoPromocion(0.30, 1.7),
      new TramoPromocion(0.50, 2.2));

  public LiquidacionParametros {
    if (diasHorizonte < 1) throw new IllegalArgumentException("diasHorizonte debe ser >= 1");
    if (ventanaDemandaDias < 1) throw new IllegalArgumentException("ventanaDemandaDias debe ser >= 1");
    tramosPromocion = (tramosPromocion == null || tramosPromocion.isEmpty())
        ? TRAMOS_DEFAULT : List.copyOf(tramosPromocion);
  }

  public static LiquidacionParametros defaults() {
    return new LiquidacionParametros(30, 90, TRAMOS_DEFAULT);
  }
}
