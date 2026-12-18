package com.tobias.service.liquidacion;

import com.tobias.model.AccionLiquidacion;
import com.tobias.model.LiquidacionPropuesta;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class LiquidacionCalculatorTest {

  private static final LocalDate HOY = LocalDate.of(2026, 12, 17);
  private final LiquidacionCalculator calc = new LiquidacionCalculator(LiquidacionParametros.defaults());

  private static LoteCandidato lote(int diasParaVencer, int stock, int stockPrevio, long salidas90,
                                    String costo, LoteCandidato.AcuerdoDevolucion acuerdo) {
    return new LoteCandidato(1, 10, "Producto", HOY.plusDays(diasParaVencer), stock, stockPrevio, salidas90,
        costo == null ? null : new BigDecimal(costo), acuerdo == null ? null : 7, acuerdo == null ? null : "Prov", acuerdo);
  }

  @Nested
  class EstimacionDeDemanda {

    @Test
    void promedioDiarioDeSalidas() {
      assertEquals(2.0, LiquidacionCalculator.demandaDiaria(180, 90), 1e-9);
    }

    @Test
    void demandaCeroSinSalidas() {
      assertEquals(0.0, LiquidacionCalculator.demandaDiaria(0, 90), 1e-9);
    }

    @Test
    void salidasNegativasSeTratanComoCero() {
      assertEquals(0.0, LiquidacionCalculator.demandaDiaria(-50, 90), 1e-9);
    }

    @Test
    void ventanaInvalidaFalla() {
      assertThrows(IllegalArgumentException.class, () -> LiquidacionCalculator.demandaDiaria(10, 0));
    }

    @Test
    void vendiblesLimitadasPorStock() {
      // 2 u/día × 30 días = 60, pero el lote tiene 40
      assertEquals(40, LiquidacionCalculator.unidadesVendibles(2.0, 30, 0, 40));
    }

    @Test
    void vendiblesDescuentanLotesQueVencenAntesFefo() {
      // 60 de demanda, 50 se las lleva el lote anterior: quedan 10 para este
      assertEquals(10, LiquidacionCalculator.unidadesVendibles(2.0, 30, 50, 100));
    }

    @Test
    void vendiblesConDemandaCeroSonCero() {
      assertEquals(0, LiquidacionCalculator.unidadesVendibles(0.0, 30, 0, 100));
    }

    @Test
    void vendiblesConStockNegativoSonCero() {
      assertEquals(0, LiquidacionCalculator.unidadesVendibles(5.0, 30, 0, -20));
    }

    @Test
    void stockPrevioNegativoNoSumaDemanda() {
      assertEquals(60, LiquidacionCalculator.unidadesVendibles(2.0, 30, -100, 100));
    }

    @Test
    void sobranteNuncaNegativo() {
      assertEquals(0, LiquidacionCalculator.unidadesSobrantes(-20, 0));
      assertEquals(0, LiquidacionCalculator.unidadesSobrantes(10, 15));
      assertEquals(40, LiquidacionCalculator.unidadesSobrantes(100, 60));
    }
  }

  @Nested
  class PerdidaEvitada {

    @Test
    void valorACosto() {
      assertEquals(new BigDecimal("1250.00"), LiquidacionCalculator.valorACosto(50, new BigDecimal("25")));
      assertNull(LiquidacionCalculator.valorACosto(50, null));
      assertEquals(new BigDecimal("0.00"), LiquidacionCalculator.valorACosto(-5, new BigDecimal("25")));
    }

    @Test
    void devolucionReintegraPorcentajeDelSobrante() {
      // 40 u × $100 × 80 % = $3.200
      assertEquals(new BigDecimal("3200.00"),
          LiquidacionCalculator.perdidaEvitadaDevolucion(40, new BigDecimal("100"), new BigDecimal("80")));
    }

    @Test
    void promocionConDemandaCeroNoVendeNada() {
      var sim = calc.simularPromocion(0.0, HOY, 30, 0, 100);
      assertEquals(0.0, sim.unidadesVendidas(), 1e-9);
      assertTrue(sim.tramos().isEmpty());
      assertEquals(new BigDecimal("0.00"), LiquidacionCalculator.perdidaEvitadaPromocion(sim, 0, new BigDecimal("100")));
    }

    @Test
    void promocionConStockNegativoNoVendeNada() {
      var sim = calc.simularPromocion(3.0, HOY, 30, 0, -10);
      assertEquals(0.0, sim.unidadesVendidas(), 1e-9);
    }

    @Test
    void promocionEscalonadaCalculaRecuperoNeto() {
      // demanda 1 u/día, 30 días -> 3 tramos de 10 días: 15 % x1.3, 30 % x1.7, 50 % x2.2
      // vendidas: 13 + 17 + 22 = 52; recupero: 13*.85 + 17*.7 + 22*.5 = 11.05 + 11.9 + 11 = 33.95
      // sin promo se venden 30 a precio normal -> neto 3.95 unidades de costo × $100 = $395
      var sim = calc.simularPromocion(1.0, HOY, 30, 0, 100);
      assertEquals(3, sim.tramos().size());
      assertEquals(52.0, sim.unidadesVendidas(), 1e-9);
      assertEquals(33.95, sim.recuperoFraccionCosto(), 1e-9);
      assertEquals(HOY, sim.tramos().get(0).desde());
      assertEquals(HOY.plusDays(29), sim.tramos().get(2).hasta());
      assertEquals(new BigDecimal("395.00"), LiquidacionCalculator.perdidaEvitadaPromocion(sim, 30, new BigDecimal("100")));
    }

    @Test
    void promocionPuedeSerNegativaSiSoloRegalaMargen() {
      // stock 10, demanda base alcanza para venderlo todo: la promo solo descuenta
      var sim = calc.simularPromocion(1.0, HOY, 30, 0, 10);
      BigDecimal pe = LiquidacionCalculator.perdidaEvitadaPromocion(sim, 10, new BigDecimal("100"));
      assertTrue(pe.signum() < 0, "esperaba pérdida evitada negativa, fue " + pe);
    }

    @Test
    void conMenosDiasQueTramosUsaLosDescuentosMasProfundos() {
      var sim = calc.simularPromocion(1.0, HOY, 2, 0, 100);
      assertEquals(2, sim.tramos().size());
      assertEquals(0.30, sim.tramos().get(0).descuento(), 1e-9);
      assertEquals(0.50, sim.tramos().get(1).descuento(), 1e-9);
    }
  }

  @Nested
  class Propuesta {

    @Test
    void sinSobranteNoHayPropuesta() {
      assertTrue(calc.evaluar(lote(30, 50, 0, 900, "100", null), HOY).isEmpty()); // 10 u/día
    }

    @Test
    void stockNegativoNoGeneraPropuesta() {
      assertTrue(calc.evaluar(lote(10, -5, 0, 90, "100", null), HOY).isEmpty());
    }

    @Test
    void demandaCeroSinAcuerdoProponeBaja() {
      LiquidacionPropuesta p = calc.evaluar(lote(20, 100, 0, 0, "50", null), HOY).orElseThrow();
      assertEquals(AccionLiquidacion.BAJA, p.getAccion());
      assertEquals(100, p.getUnidadesSobrantes());
      assertEquals(new BigDecimal("5000.00"), p.getValorSobrante());
      assertEquals(new BigDecimal("0.00"), p.getPerdidaEvitada());
      assertTrue(p.getMotivo().contains("Sin ventas"));
    }

    @Test
    void demandaCeroConAcuerdoVigenteProponeDevolucion() {
      var acuerdo = new LoteCandidato.AcuerdoDevolucion(15, new BigDecimal("80"));
      LiquidacionPropuesta p = calc.evaluar(lote(20, 100, 0, 0, "50", acuerdo), HOY).orElseThrow();
      assertEquals(AccionLiquidacion.DEVOLUCION, p.getAccion());
      assertEquals(new BigDecimal("4000.00"), p.getPerdidaEvitada());
      assertEquals(7, p.getProveedorId());
    }

    @Test
    void acuerdoFueraDePlazoNoPermiteDevolucion() {
      var acuerdo = new LoteCandidato.AcuerdoDevolucion(45, new BigDecimal("80"));
      LiquidacionPropuesta p = calc.evaluar(lote(20, 100, 0, 0, "50", acuerdo), HOY).orElseThrow();
      assertEquals(AccionLiquidacion.BAJA, p.getAccion());
      assertTrue(p.getMotivo().contains("Fuera de plazo"));
    }

    @Test
    void conDemandaYSinAcuerdoProponePromocion() {
      // 1 u/día (90 en 90 días), 30 días, 100 u -> sobran 70; la promo vende 52 (22 extra)
      LiquidacionPropuesta p = calc.evaluar(lote(30, 100, 0, 90, "100", null), HOY).orElseThrow();
      assertEquals(AccionLiquidacion.PROMOCION, p.getAccion());
      assertEquals(30, p.getUnidadesVendibles());
      assertEquals(70, p.getUnidadesSobrantes());
      assertEquals(new BigDecimal("395.00"), p.getPerdidaEvitada());
      assertTrue(p.getDetalleAccion().startsWith("15% del 2026-12-17"));
      // Plan estructurado que usa la pantalla
      assertEquals(3, p.getTramos().size());
      assertEquals(0.15, p.getTramos().get(0).descuento(), 1e-9);
      assertEquals(HOY, p.getTramos().get(0).desde());
      assertEquals(HOY.plusDays(29), p.getTramos().get(2).hasta());
      assertEquals(22, p.getTramos().get(2).unidades());
      assertTrue(p.getMotivo().contains("$ 7.000,00"), p.getMotivo());
    }

    @Test
    void soloLaPromocionTienePlan() {
      LiquidacionPropuesta p = calc.evaluar(lote(20, 100, 0, 0, "50", null), HOY).orElseThrow();
      assertNull(p.getPlanPromocion());
      assertTrue(p.getTramos().isEmpty());
    }

    @Test
    void eligeLaAccionConMayorPerdidaEvitada() {
      // promo recupera $395; devolución de 70 u × $100 × 60 % = $4.200
      var acuerdo = new LoteCandidato.AcuerdoDevolucion(10, new BigDecimal("60"));
      LiquidacionPropuesta p = calc.evaluar(lote(30, 100, 0, 90, "100", acuerdo), HOY).orElseThrow();
      assertEquals(AccionLiquidacion.DEVOLUCION, p.getAccion());
      assertEquals(new BigDecimal("4200.00"), p.getPerdidaEvitada());
    }

    @Test
    void loteVencidoSiempreBaja() {
      var acuerdo = new LoteCandidato.AcuerdoDevolucion(0, new BigDecimal("100"));
      LiquidacionPropuesta p = calc.evaluar(lote(-3, 20, 0, 900, "10", acuerdo), HOY).orElseThrow();
      assertEquals(AccionLiquidacion.BAJA, p.getAccion());
      assertEquals(20, p.getUnidadesSobrantes());
      assertTrue(p.getMotivo().startsWith("Lote vencido hace 3 días"));
    }

    @Test
    void sinCostoDecidePorUnidadesYNoValua() {
      LiquidacionPropuesta p = calc.evaluar(lote(30, 100, 0, 90, null, null), HOY).orElseThrow();
      assertEquals(AccionLiquidacion.PROMOCION, p.getAccion());
      assertNull(p.getPerdidaEvitada());
      assertNull(p.getValorSobrante());
    }

    @Test
    void fefoAumentaElSobrante() {
      Optional<LiquidacionPropuesta> sinPrevio = calc.evaluar(lote(30, 100, 0, 180, "1", null), HOY);
      Optional<LiquidacionPropuesta> conPrevio = calc.evaluar(lote(30, 100, 50, 180, "1", null), HOY);
      assertEquals(40, sinPrevio.orElseThrow().getUnidadesSobrantes());
      assertEquals(90, conPrevio.orElseThrow().getUnidadesSobrantes());
    }
  }
}
