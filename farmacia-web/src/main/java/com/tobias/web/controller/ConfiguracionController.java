package com.tobias.web.controller;

import com.tobias.web.security.AdminGuard;
import com.tobias.web.service.ConfiguracionService;
import com.tobias.web.service.ExportService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.Map;

/** Configuración del sistema. Cualquier usuario la lee; solo un administrador la cambia o exporta datos. */
@RestController
@RequestMapping("/api/configuracion")
public class ConfiguracionController {

  private final ConfiguracionService configuracion;
  private final ExportService exportService;
  private final AdminGuard adminGuard;

  public ConfiguracionController(ConfiguracionService configuracion, ExportService exportService, AdminGuard adminGuard) {
    this.configuracion = configuracion;
    this.exportService = exportService;
    this.adminGuard = adminGuard;
  }

  @GetMapping
  public Map<String, Object> leer(Authentication auth) throws Exception {
    return Map.of("valores", configuracion.leer(), "defaults", configuracion.defaults(),
        "editable", adminGuard.esAdmin(auth));
  }

  @PutMapping
  public ResponseEntity<?> guardar(@RequestBody Map<String, String> cambios, Authentication auth) throws Exception {
    if (!adminGuard.esAdmin(auth)) return prohibido();
    try {
      return ResponseEntity.ok(Map.of("valores", configuracion.guardar(cambios)));
    } catch (IllegalArgumentException e) {
      return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
    }
  }

  /** Descarga productos, lotes y movimientos en un Excel. */
  @GetMapping("/exportar")
  public ResponseEntity<?> exportar(Authentication auth) throws Exception {
    if (!adminGuard.esAdmin(auth)) return prohibido();
    byte[] xlsx = exportService.exportarTodo();
    String nombre = "farmacia-" + LocalDate.now() + ".xlsx";
    return ResponseEntity.ok()
        .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + nombre + "\"")
        .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
        .body(xlsx);
  }

  private static ResponseEntity<?> prohibido() {
    return ResponseEntity.status(HttpStatus.FORBIDDEN)
        .body(Map.of("error", "Solo un usuario con rol ADMINISTRADOR puede cambiar la configuración"));
  }
}
