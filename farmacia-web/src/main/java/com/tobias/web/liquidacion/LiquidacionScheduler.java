package com.tobias.web.liquidacion;

import com.tobias.service.LiquidacionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import java.time.LocalDate;
import java.time.ZoneId;

/**
 * Corrida diaria del agente. Solo genera propuestas PENDIENTE.
 * Se desactiva con farmacia.liquidacion.scheduler.enabled=false.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "farmacia.liquidacion.scheduler.enabled", havingValue = "true", matchIfMissing = true)
public class LiquidacionScheduler {

  private static final Logger log = LoggerFactory.getLogger(LiquidacionScheduler.class);

  private final LiquidacionService service;
  private final ZoneId zona;

  public LiquidacionScheduler(LiquidacionService service,
                              @Value("${farmacia.liquidacion.scheduler.zone:America/Argentina/Buenos_Aires}") String zona) {
    this.service = service;
    this.zona = ZoneId.of(zona);
  }

  @Scheduled(cron = "${farmacia.liquidacion.scheduler.cron:0 0 6 * * *}",
             zone = "${farmacia.liquidacion.scheduler.zone:America/Argentina/Buenos_Aires}")
  public void generarDiario() {
    try {
      LiquidacionService.ResultadoGeneracion r = service.generarPropuestas(LocalDate.now(zona));
      log.info("Liquidación: {} lotes evaluados, {} propuestas guardadas, {} omitidas por decisión previa",
          r.lotesEvaluados(), r.propuestasGuardadas(), r.omitidasPorDecisionPrevia());
    } catch (Exception e) {
      log.error("Liquidación: falló la generación diaria de propuestas", e);
    }
  }
}
