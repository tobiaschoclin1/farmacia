package com.tobias.service.liquidacion;

import com.tobias.model.AccionLiquidacion;
import com.tobias.model.LiquidacionPropuesta;
import com.tobias.service.liquidacion.LiquidacionParametros.TramoPromocion;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Cálculos puros del agente de liquidación (sin acceso a base de datos).
 *
 * <p>Modelo de valuación: el esquema solo tiene costo, no precio de venta. Por eso todo se valúa a costo:
 * una unidad vendida a precio normal "recupera" su costo; con descuento d recupera costo × (1 − d);
 * una unidad dada de baja recupera 0. La pérdida evitada de una acción es lo que recupera frente a no hacer
 * nada (vender lo que se pueda a precio normal y dar de baja el resto).</p>
 */
public final class LiquidacionCalculator {

  private static final BigDecimal CIEN = BigDecimal.valueOf(100);
  private static final Locale ES_AR = Locale.forLanguageTag("es-AR");

  private final LiquidacionParametros parametros;

  public LiquidacionCalculator(LiquidacionParametros parametros) {
    this.parametros = parametros;
  }

  // ------------------------------------------------------------------ demanda

  /** Demanda diaria promedio. Salidas negativas (datos inconsistentes) se tratan como 0. */
  public static double demandaDiaria(long salidasVentana, int ventanaDias) {
    if (ventanaDias <= 0) throw new IllegalArgumentException("ventanaDias debe ser > 0");
    return Math.max(0L, salidasVentana) / (double) ventanaDias;
  }

  /**
   * Unidades del lote que se estima vender antes del vencimiento a precio normal.
   * La demanda de esos días la consumen primero los lotes que vencen antes (FEFO).
   * Stock negativo o lote vencido: 0.
   */
  public static int unidadesVendibles(double demandaDiaria, int diasParaVencer, int stockPrevioFefo, int stockLote) {
    if (stockLote <= 0 || diasParaVencer <= 0 || demandaDiaria <= 0) return 0;
    double capacidad = demandaDiaria * diasParaVencer - Math.max(0, stockPrevioFefo);
    return clamp((long) Math.floor(capacidad), stockLote);
  }

  /** Sobrante estimado al vencimiento. Nunca negativo. */
  public static int unidadesSobrantes(int stockLote, int unidadesVendibles) {
    return Math.max(0, Math.max(0, stockLote) - Math.max(0, unidadesVendibles));
  }

  /** Valor a costo de una cantidad. null si no hay costo. */
  public static BigDecimal valorACosto(int unidades, BigDecimal costoUnitario) {
    if (costoUnitario == null) return null;
    return costoUnitario.multiply(BigDecimal.valueOf(Math.max(0, unidades))).setScale(2, RoundingMode.HALF_UP);
  }

  // ------------------------------------------------------------- pérdida evitada

  /** Reintegro de devolver el sobrante: sobrante × costo × porcentaje. */
  public static BigDecimal perdidaEvitadaDevolucion(int sobrante, BigDecimal costoUnitario, BigDecimal porcentajeReintegro) {
    if (costoUnitario == null || porcentajeReintegro == null) return null;
    return valorACosto(sobrante, costoUnitario)
        .multiply(porcentajeReintegro).divide(CIEN, 2, RoundingMode.HALF_UP);
  }

  /**
   * Resultado de simular la promoción escalonada.
   * recuperoFraccionCosto = Σ unidades vendidas × (1 − descuento), expresado en unidades de costo.
   */
  public record SimulacionPromocion(List<Tramo> tramos, double unidadesVendidas, double recuperoFraccionCosto) {
    /** Un escalón simulado: fechas, descuento y unidades del lote vendidas en él. */
    public record Tramo(LocalDate desde, LocalDate hasta, double descuento, double unidadesVendidas) {}
  }

  /**
   * Simula la promoción: divide los días restantes en tramos iguales (descuento creciente).
   * En cada tramo la demanda es demanda × días × multiplicador; primero se consume el stock previo (FEFO)
   * y luego el del lote, hasta agotarlo.
   */
  public SimulacionPromocion simularPromocion(double demandaDiaria, LocalDate hoy, int diasParaVencer,
                                              int stockPrevioFefo, int stockLote) {
    List<SimulacionPromocion.Tramo> tramos = new ArrayList<>();
    if (diasParaVencer <= 0 || stockLote <= 0 || demandaDiaria <= 0) {
      return new SimulacionPromocion(tramos, 0, 0);
    }
    List<TramoPromocion> escala = parametros.tramosPromocion();
    // Si quedan menos días que tramos, se usan los últimos (descuentos más profundos).
    int n = Math.min(escala.size(), diasParaVencer);
    List<TramoPromocion> usados = escala.subList(escala.size() - n, escala.size());

    double previoPendiente = Math.max(0, stockPrevioFefo);
    double stockPendiente = stockLote;
    double vendidas = 0;
    double recupero = 0;
    int base = diasParaVencer / n;
    int resto = diasParaVencer % n;
    LocalDate desde = hoy;
    for (int i = 0; i < n; i++) {
      int dias = base + (i < resto ? 1 : 0);
      TramoPromocion t = usados.get(i);
      double demanda = demandaDiaria * dias * t.multiplicadorVenta();
      double consumePrevio = Math.min(previoPendiente, demanda);
      previoPendiente -= consumePrevio;
      double delLote = Math.min(stockPendiente, demanda - consumePrevio);
      stockPendiente -= delLote;
      vendidas += delLote;
      recupero += delLote * (1 - t.descuento());
      LocalDate hasta = desde.plusDays(dias - 1L);
      tramos.add(new SimulacionPromocion.Tramo(desde, hasta, t.descuento(), delLote));
      desde = hasta.plusDays(1);
    }
    return new SimulacionPromocion(tramos, vendidas, recupero);
  }

  /**
   * Pérdida evitada por la promoción frente a no hacer nada:
   * costo × (recupero con promoción − unidades que se venderían igual a precio normal).
   * Puede ser negativa (el descuento regala margen sin vender más).
   */
  public static BigDecimal perdidaEvitadaPromocion(SimulacionPromocion sim, int unidadesVendiblesSinPromo,
                                                   BigDecimal costoUnitario) {
    if (costoUnitario == null) return null;
    double neto = sim.recuperoFraccionCosto() - unidadesVendiblesSinPromo;
    return costoUnitario.multiply(BigDecimal.valueOf(neto)).setScale(2, RoundingMode.HALF_UP);
  }

  // --------------------------------------------------------------- propuesta

  /**
   * Evalúa un lote. Devuelve vacío si no hay nada que proponer (stock ≤ 0 o sin sobrante).
   * Elige la acción con mayor pérdida evitada; si no hay costo, decide por unidades.
   */
  public Optional<LiquidacionPropuesta> evaluar(LoteCandidato lote, LocalDate hoy) {
    if (lote.stockLote() <= 0 || lote.fechaVencimiento() == null) return Optional.empty();

    int dias = (int) ChronoUnit.DAYS.between(hoy, lote.fechaVencimiento());
    double demanda = demandaDiaria(lote.salidasVentana(), parametros.ventanaDemandaDias());
    int vendibles = unidadesVendibles(demanda, dias, lote.stockPrevioFefo(), lote.stockLote());
    int sobrante = unidadesSobrantes(lote.stockLote(), vendibles);
    if (sobrante == 0) return Optional.empty();

    BigDecimal costo = lote.costoUnitario();
    LiquidacionPropuesta p = new LiquidacionPropuesta();
    p.setLoteId(lote.loteId());
    p.setProductoId(lote.productoId());
    p.setProductoNombre(lote.productoNombre());
    p.setFechaVencimiento(lote.fechaVencimiento());
    p.setDiasParaVencer(dias);
    p.setStockLote(lote.stockLote());
    p.setDemandaDiaria(BigDecimal.valueOf(demanda).setScale(4, RoundingMode.HALF_UP));
    p.setUnidadesVendibles(vendibles);
    p.setUnidadesSobrantes(sobrante);
    p.setCostoUnitario(costo);
    p.setValorSobrante(valorACosto(sobrante, costo));
    p.setProveedorId(lote.proveedorId());
    p.setProveedorNombre(lote.proveedorNombre());

    String base = String.format(ES_AR, "Demanda %.2f u/día (últimos %d días). Se venden ~%d de %d u antes de vencer; sobran %d u",
        demanda, parametros.ventanaDemandaDias(), vendibles, lote.stockLote(), sobrante);
    String valorTxt = costo == null ? " (lote sin costo cargado)" : " (valor a costo " + pesos(p.getValorSobrante()) + ")";

    if (dias <= 0) {
      p.setAccion(AccionLiquidacion.BAJA);
      p.setDetalleAccion("Dar de baja " + sobrante + " u");
      p.setMotivo("Lote vencido" + (dias < 0 ? " hace " + (-dias) + " días" : " hoy")
          + ": no se puede vender ni devolver. " + sobrante + " u" + valorTxt + ".");
      p.setPerdidaEvitada(costo == null ? null : BigDecimal.ZERO.setScale(2));
      return Optional.of(p);
    }

    // Candidato: devolución
    LoteCandidato.AcuerdoDevolucion acuerdo = lote.acuerdo();
    boolean devolucionPosible = acuerdo != null && dias >= acuerdo.diasMinimosRestantes();
    BigDecimal peDevolucion = devolucionPosible
        ? perdidaEvitadaDevolucion(sobrante, costo, acuerdo.porcentajeReintegro()) : null;

    // Candidato: promoción
    SimulacionPromocion sim = simularPromocion(demanda, hoy, dias, lote.stockPrevioFefo(), lote.stockLote());
    double extra = sim.unidadesVendidas() - vendibles;
    boolean promoVendeMas = extra >= 1;
    BigDecimal pePromo = promoVendeMas ? perdidaEvitadaPromocion(sim, vendibles, costo) : null;

    AccionLiquidacion accion;
    if (costo != null) {
      BigDecimal mejor = BigDecimal.ZERO;
      accion = AccionLiquidacion.BAJA;
      if (pePromo != null && pePromo.compareTo(mejor) > 0) { mejor = pePromo; accion = AccionLiquidacion.PROMOCION; }
      if (peDevolucion != null && peDevolucion.compareTo(mejor) > 0) { accion = AccionLiquidacion.DEVOLUCION; }
    } else {
      accion = devolucionPosible ? AccionLiquidacion.DEVOLUCION
          : promoVendeMas ? AccionLiquidacion.PROMOCION : AccionLiquidacion.BAJA;
    }

    switch (accion) {
      case DEVOLUCION -> {
        p.setAccion(AccionLiquidacion.DEVOLUCION);
        p.setPerdidaEvitada(peDevolucion);
        p.setDetalleAccion("Devolver " + sobrante + " u a " + nombreProveedor(lote)
            + " (reintegro " + acuerdo.porcentajeReintegro().stripTrailingZeros().toPlainString() + "% del costo)");
        p.setMotivo(base + valorTxt + ". El proveedor acepta devoluciones con al menos "
            + acuerdo.diasMinimosRestantes() + " días de vida y al lote le quedan " + dias + "."
            + (pePromo != null ? " La promoción recuperaría " + pesos(pePromo) + "." : ""));
      }
      case PROMOCION -> {
        p.setAccion(AccionLiquidacion.PROMOCION);
        p.setPerdidaEvitada(pePromo);
        p.setDetalleAccion(describirTramos(sim));
        p.setPlanPromocion(serializarTramos(sim));
        p.setMotivo(base + valorTxt + ". Con descuento escalonado se estiman ~"
            + Math.round(extra) + " u vendidas de más."
            + (acuerdo == null ? " Sin acuerdo de devolución." : devolucionPosible ? " La devolución recuperaría " + pesos(peDevolucion) + "."
                : " Fuera de plazo de devolución (mín. " + acuerdo.diasMinimosRestantes() + " días)."));
      }
      default -> {
        p.setAccion(AccionLiquidacion.BAJA);
        p.setPerdidaEvitada(costo == null ? null : BigDecimal.ZERO.setScale(2));
        p.setDetalleAccion("Dar de baja " + sobrante + " u al vencimiento");
        StringBuilder m = new StringBuilder(base).append(valorTxt).append(".");
        if (demanda == 0) m.append(" Sin ventas en la ventana: una promoción no tiene demanda sobre la cual actuar.");
        else if (!promoVendeMas) m.append(" La promoción no agrega ventas relevantes.");
        else m.append(" La promoción no compensa el descuento.");
        if (acuerdo == null) m.append(" Sin acuerdo de devolución con el proveedor.");
        else if (!devolucionPosible) m.append(" Fuera de plazo de devolución (mín. ").append(acuerdo.diasMinimosRestantes()).append(" días).");
        p.setMotivo(m.toString());
      }
    }
    return Optional.of(p);
  }

  /** Importe en formato argentino: $ 1.234,50 */
  static String pesos(BigDecimal v) {
    NumberFormat f = NumberFormat.getNumberInstance(ES_AR);
    f.setMinimumFractionDigits(2);
    f.setMaximumFractionDigits(2);
    return "$ " + f.format(v);
  }

  private static String nombreProveedor(LoteCandidato lote) {
    return lote.proveedorNombre() != null ? lote.proveedorNombre() : "el proveedor";
  }

  private static String describirTramos(SimulacionPromocion sim) {
    StringBuilder sb = new StringBuilder();
    for (SimulacionPromocion.Tramo t : sim.tramos()) {
      if (sb.length() > 0) sb.append("; ");
      sb.append(Math.round(t.descuento() * 100)).append("% del ").append(t.desde()).append(" al ").append(t.hasta())
          .append(" (~").append(Math.round(t.unidadesVendidas())).append(" u)");
    }
    return sb.toString();
  }

  private static String serializarTramos(SimulacionPromocion sim) {
    StringBuilder sb = new StringBuilder();
    for (SimulacionPromocion.Tramo t : sim.tramos()) {
      if (sb.length() > 0) sb.append(';');
      sb.append(t.descuento()).append('|').append(t.desde()).append('|').append(t.hasta())
          .append('|').append(Math.round(t.unidadesVendidas()));
    }
    return sb.toString();
  }

  private static int clamp(long value, int max) {
    if (value < 0) return 0;
    return (int) Math.min(value, max);
  }
}
