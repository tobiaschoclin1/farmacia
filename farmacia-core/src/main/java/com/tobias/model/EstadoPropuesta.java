package com.tobias.model;

/** Ciclo de vida de una propuesta de liquidación. El agente nunca ejecuta: solo crea PENDIENTE. */
public enum EstadoPropuesta {
  PENDIENTE,
  APROBADA,
  RECHAZADA,
  EJECUTADA
}
