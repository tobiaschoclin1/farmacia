package com.tobias.service;

import com.tobias.dao.LiquidacionDao;
import com.tobias.dao.LiquidacionDao.LoteConStock;
import com.tobias.model.AccionLiquidacion;
import com.tobias.model.EstadoPropuesta;
import com.tobias.model.LiquidacionPropuesta;
import com.tobias.service.liquidacion.LiquidacionCalculator;
import com.tobias.service.liquidacion.LiquidacionParametros;
import com.tobias.service.liquidacion.LoteCandidato;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Agente "Liquidación de vencimientos".
 *
 * <p>Solo PROPONE: genera filas en liquidacion_propuesta en estado PENDIENTE. Aprobar o rechazar
 * cambia únicamente el estado de la propuesta; no modifica stock ni precios. La ejecución de una
 * propuesta aprobada queda fuera de este agente.</p>
 */
public class LiquidacionService {

  private final LiquidacionDao dao;
  private final LiquidacionParametros parametros;
  private final LiquidacionCalculator calculator;
  private final ZoneId zona;

  public LiquidacionService(LiquidacionDao dao, LiquidacionParametros parametros) {
    this(dao, parametros, ZoneId.systemDefault());
  }

  /** @param zona zona horaria con la que se registran fecha de generación y de resolución */
  public LiquidacionService(LiquidacionDao dao, LiquidacionParametros parametros, ZoneId zona) {
    this.dao = dao;
    this.parametros = parametros;
    this.calculator = new LiquidacionCalculator(parametros);
    this.zona = zona;
  }

  /** Fecha de hoy en la zona configurada. */
  public LocalDate hoy() {
    return LocalDate.now(zona);
  }

  public LiquidacionParametros getParametros() {
    return parametros;
  }

  /** Resultado de una corrida. */
  public record ResultadoGeneracion(int lotesEvaluados, int propuestasGuardadas, int omitidasPorDecisionPrevia) {}

  /** Evalúa los lotes que vencen dentro del horizonte (o ya vencidos con stock) y guarda propuestas. */
  public ResultadoGeneracion generarPropuestas(LocalDate hoy) throws Exception {
    List<LoteConStock> lotes = dao.lotesConStock();
    Map<Integer, Long> salidas = dao.salidasPorProductoDesde(hoy.minusDays(parametros.ventanaDemandaDias()));
    Map<Integer, List<LoteConStock>> porProducto = lotes.stream()
        .collect(Collectors.groupingBy(LoteConStock::productoId));

    LocalDateTime ahora = LocalDateTime.now(zona);
    int evaluados = 0, guardadas = 0, omitidas = 0;
    for (LoteConStock l : lotes) {
      long dias = ChronoUnit.DAYS.between(hoy, l.fechaVencimiento());
      if (dias > parametros.diasHorizonte()) continue;
      evaluados++;
      LoteCandidato candidato = aCandidato(l, stockPrevioFefo(l, porProducto.get(l.productoId()), hoy),
          salidas.getOrDefault(l.productoId(), 0L));
      Optional<LiquidacionPropuesta> propuesta = calculator.evaluar(candidato, hoy);
      if (propuesta.isEmpty()) continue;
      if (dao.guardar(propuesta.get(), ahora)) guardadas++; else omitidas++;
    }
    return new ResultadoGeneracion(evaluados, guardadas, omitidas);
  }

  public List<LiquidacionPropuesta> listarPendientes() throws Exception {
    return dao.listarPorEstado(EstadoPropuesta.PENDIENTE);
  }

  public List<LiquidacionPropuesta> listar(EstadoPropuesta estado) throws Exception {
    return dao.listarPorEstado(estado);
  }

  /** Totales para el tablero y el menú. */
  public record Resumen(int pendientes, int aprobadas, int rechazadas, int ejecutadas,
                        BigDecimal valorEnRiesgo, BigDecimal perdidaEvitada, long unidadesSobrantes,
                        Map<AccionLiquidacion, Integer> pendientesPorAccion, String ultimaGeneracion,
                        int diasHorizonte) {}

  public Resumen resumen() throws Exception {
    List<LiquidacionPropuesta> pend = dao.listarPorEstado(EstadoPropuesta.PENDIENTE);
    Map<EstadoPropuesta, Integer> conteo = dao.contarPorEstado();
    BigDecimal valor = BigDecimal.ZERO, evitada = BigDecimal.ZERO;
    long sobrantes = 0;
    Map<AccionLiquidacion, Integer> porAccion = new EnumMap<>(AccionLiquidacion.class);
    for (AccionLiquidacion a : AccionLiquidacion.values()) porAccion.put(a, 0);
    for (LiquidacionPropuesta p : pend) {
      if (p.getValorSobrante() != null) valor = valor.add(p.getValorSobrante());
      if (p.getPerdidaEvitada() != null) evitada = evitada.add(p.getPerdidaEvitada());
      sobrantes += p.getUnidadesSobrantes();
      porAccion.merge(p.getAccion(), 1, Integer::sum);
    }
    return new Resumen(conteo.get(EstadoPropuesta.PENDIENTE), conteo.get(EstadoPropuesta.APROBADA),
        conteo.get(EstadoPropuesta.RECHAZADA), conteo.get(EstadoPropuesta.EJECUTADA),
        valor.setScale(2, RoundingMode.HALF_UP), evitada.setScale(2, RoundingMode.HALF_UP), sobrantes,
        porAccion, dao.ultimaGeneracion(), parametros.diasHorizonte());
  }

  /** Marca la propuesta como APROBADA. No ejecuta la acción. */
  public LiquidacionPropuesta aprobar(int id, String usuario) throws Exception {
    return resolver(id, EstadoPropuesta.APROBADA, usuario);
  }

  /** Marca la propuesta como RECHAZADA. */
  public LiquidacionPropuesta rechazar(int id, String usuario) throws Exception {
    return resolver(id, EstadoPropuesta.RECHAZADA, usuario);
  }

  private LiquidacionPropuesta resolver(int id, EstadoPropuesta hacia, String usuario) throws Exception {
    LiquidacionPropuesta actual = dao.buscarPorId(id)
        .orElseThrow(() -> new NoSuchElementException("No existe la propuesta " + id));
    if (actual.getEstado() != EstadoPropuesta.PENDIENTE
        || !dao.cambiarEstado(id, EstadoPropuesta.PENDIENTE, hacia, usuario, LocalDateTime.now(zona))) {
      throw new IllegalStateException("La propuesta " + id + " ya no está PENDIENTE");
    }
    return dao.buscarPorId(id).orElseThrow();
  }

  /** Stock de lotes del mismo producto que vencen antes que este y todavía se pueden vender. */
  static int stockPrevioFefo(LoteConStock lote, List<LoteConStock> mismoProducto, LocalDate hoy) {
    if (mismoProducto == null) return 0;
    long total = 0;
    for (LoteConStock o : mismoProducto) {
      if (o.loteId() == lote.loteId()) continue;
      boolean venceAntes = o.fechaVencimiento().isBefore(lote.fechaVencimiento())
          || (o.fechaVencimiento().equals(lote.fechaVencimiento()) && o.loteId() < lote.loteId());
      if (venceAntes && o.fechaVencimiento().isAfter(hoy)) total += Math.max(0, o.cantidad());
    }
    return (int) Math.min(total, Integer.MAX_VALUE);
  }

  private static LoteCandidato aCandidato(LoteConStock l, int stockPrevio, long salidas) {
    LoteCandidato.AcuerdoDevolucion acuerdo = l.acuerdoDiasMinimos() == null || l.acuerdoPorcentaje() == null
        ? null : new LoteCandidato.AcuerdoDevolucion(l.acuerdoDiasMinimos(), l.acuerdoPorcentaje());
    return new LoteCandidato(l.loteId(), l.productoId(), l.productoNombre(), l.fechaVencimiento(), l.cantidad(),
        stockPrevio, salidas, l.costoUnitario(), l.proveedorId(), l.proveedorNombre(), acuerdo);
  }
}
