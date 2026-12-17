package com.tobias.model;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Fila de liquidacion_propuesta. */
public class LiquidacionPropuesta {
  private Integer id;
  private int loteId;
  private int productoId;
  private String productoNombre;
  private String fechaGeneracion;
  private LocalDate fechaVencimiento;
  private int diasParaVencer;
  private int stockLote;
  private BigDecimal demandaDiaria;
  private int unidadesVendibles;
  private int unidadesSobrantes;
  private BigDecimal costoUnitario;
  private BigDecimal valorSobrante;
  private AccionLiquidacion accion;
  private String detalleAccion;
  private Integer proveedorId;
  private String proveedorNombre;
  private String motivo;
  private BigDecimal perdidaEvitada;
  private EstadoPropuesta estado = EstadoPropuesta.PENDIENTE;
  private String resueltoPor;
  private String fechaResolucion;

  public Integer getId() { return id; }
  public void setId(Integer id) { this.id = id; }
  public int getLoteId() { return loteId; }
  public void setLoteId(int loteId) { this.loteId = loteId; }
  public int getProductoId() { return productoId; }
  public void setProductoId(int productoId) { this.productoId = productoId; }
  public String getProductoNombre() { return productoNombre; }
  public void setProductoNombre(String productoNombre) { this.productoNombre = productoNombre; }
  public String getFechaGeneracion() { return fechaGeneracion; }
  public void setFechaGeneracion(String fechaGeneracion) { this.fechaGeneracion = fechaGeneracion; }
  public LocalDate getFechaVencimiento() { return fechaVencimiento; }
  public void setFechaVencimiento(LocalDate fechaVencimiento) { this.fechaVencimiento = fechaVencimiento; }
  public int getDiasParaVencer() { return diasParaVencer; }
  public void setDiasParaVencer(int diasParaVencer) { this.diasParaVencer = diasParaVencer; }
  public int getStockLote() { return stockLote; }
  public void setStockLote(int stockLote) { this.stockLote = stockLote; }
  public BigDecimal getDemandaDiaria() { return demandaDiaria; }
  public void setDemandaDiaria(BigDecimal demandaDiaria) { this.demandaDiaria = demandaDiaria; }
  public int getUnidadesVendibles() { return unidadesVendibles; }
  public void setUnidadesVendibles(int unidadesVendibles) { this.unidadesVendibles = unidadesVendibles; }
  public int getUnidadesSobrantes() { return unidadesSobrantes; }
  public void setUnidadesSobrantes(int unidadesSobrantes) { this.unidadesSobrantes = unidadesSobrantes; }
  public BigDecimal getCostoUnitario() { return costoUnitario; }
  public void setCostoUnitario(BigDecimal costoUnitario) { this.costoUnitario = costoUnitario; }
  public BigDecimal getValorSobrante() { return valorSobrante; }
  public void setValorSobrante(BigDecimal valorSobrante) { this.valorSobrante = valorSobrante; }
  public AccionLiquidacion getAccion() { return accion; }
  public void setAccion(AccionLiquidacion accion) { this.accion = accion; }
  public String getDetalleAccion() { return detalleAccion; }
  public void setDetalleAccion(String detalleAccion) { this.detalleAccion = detalleAccion; }
  public Integer getProveedorId() { return proveedorId; }
  public void setProveedorId(Integer proveedorId) { this.proveedorId = proveedorId; }
  public String getProveedorNombre() { return proveedorNombre; }
  public void setProveedorNombre(String proveedorNombre) { this.proveedorNombre = proveedorNombre; }
  public String getMotivo() { return motivo; }
  public void setMotivo(String motivo) { this.motivo = motivo; }
  public BigDecimal getPerdidaEvitada() { return perdidaEvitada; }
  public void setPerdidaEvitada(BigDecimal perdidaEvitada) { this.perdidaEvitada = perdidaEvitada; }
  public EstadoPropuesta getEstado() { return estado; }
  public void setEstado(EstadoPropuesta estado) { this.estado = estado; }
  public String getResueltoPor() { return resueltoPor; }
  public void setResueltoPor(String resueltoPor) { this.resueltoPor = resueltoPor; }
  public String getFechaResolucion() { return fechaResolucion; }
  public void setFechaResolucion(String fechaResolucion) { this.fechaResolucion = fechaResolucion; }
}
