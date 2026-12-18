package com.tobias.model;

/** Acción que el agente de liquidación propone para un lote próximo a vencer. */
public enum AccionLiquidacion {
  /** Promoción con descuento escalonado hasta el vencimiento. */
  PROMOCION,
  /** Devolución al proveedor según su acuerdo de devolución. */
  DEVOLUCION,
  /** Baja del sobrante (destrucción / descarte). */
  BAJA
}
