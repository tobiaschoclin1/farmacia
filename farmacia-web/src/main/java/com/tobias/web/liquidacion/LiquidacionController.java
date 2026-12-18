package com.tobias.web.liquidacion;

import com.tobias.model.EstadoPropuesta;
import com.tobias.model.LiquidacionPropuesta;
import com.tobias.service.LiquidacionService;
import com.tobias.web.security.AdminGuard;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

/**
 * Propuestas del agente de liquidación de vencimientos. Solo rol ADMINISTRADOR.
 * Aprobar/rechazar cambia el estado de la propuesta; no toca stock ni precios.
 */
@RestController
@RequestMapping("/api/liquidaciones")
public class LiquidacionController {

  private final LiquidacionService service;
  private final AdminGuard adminGuard;

  public LiquidacionController(LiquidacionService service, AdminGuard adminGuard) {
    this.service = service;
    this.adminGuard = adminGuard;
  }

  /** Propuestas pendientes (por defecto) o, con ?estado=, el historial de ese estado. */
  @GetMapping
  public ResponseEntity<?> listar(@RequestParam(required = false) String estado, Authentication auth) throws Exception {
    if (!adminGuard.esAdmin(auth)) return prohibido();
    if (estado == null || estado.isBlank()) return ResponseEntity.ok(service.listarPendientes());
    EstadoPropuesta e;
    try {
      e = EstadoPropuesta.valueOf(estado.trim().toUpperCase());
    } catch (IllegalArgumentException ex) {
      return ResponseEntity.badRequest().body(Map.of("error", "Estado inválido: " + estado));
    }
    List<LiquidacionPropuesta> lista = service.listar(e);
    return ResponseEntity.ok(lista);
  }

  /** Totales para el tablero, el menú y los indicadores de la página. */
  @GetMapping("/resumen")
  public ResponseEntity<?> resumen(Authentication auth) throws Exception {
    if (!adminGuard.esAdmin(auth)) return prohibido();
    return ResponseEntity.ok(service.resumen());
  }

  /** Corre el análisis ahora. Solo genera o actualiza propuestas PENDIENTE; no ejecuta nada. */
  @PostMapping("/generar")
  public ResponseEntity<?> generar(Authentication auth) throws Exception {
    if (!adminGuard.esAdmin(auth)) return prohibido();
    return ResponseEntity.ok(service.generarPropuestas(service.hoy()));
  }

  @PostMapping("/{id}/aprobar")
  public ResponseEntity<?> aprobar(@PathVariable int id, Authentication auth) throws Exception {
    if (!adminGuard.esAdmin(auth)) return prohibido();
    return resolver(() -> service.aprobar(id, adminGuard.emailDe(auth)));
  }

  @PostMapping("/{id}/rechazar")
  public ResponseEntity<?> rechazar(@PathVariable int id, Authentication auth) throws Exception {
    if (!adminGuard.esAdmin(auth)) return prohibido();
    return resolver(() -> service.rechazar(id, adminGuard.emailDe(auth)));
  }

  private interface Accion { LiquidacionPropuesta run() throws Exception; }

  private ResponseEntity<?> resolver(Accion accion) throws Exception {
    try {
      return ResponseEntity.ok(accion.run());
    } catch (NoSuchElementException e) {
      return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", e.getMessage()));
    } catch (IllegalStateException e) {
      return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", e.getMessage()));
    }
  }

  private static ResponseEntity<?> prohibido() {
    return ResponseEntity.status(HttpStatus.FORBIDDEN)
        .body(Map.of("error", "Solo un usuario con rol ADMINISTRADOR puede gestionar liquidaciones"));
  }
}
