package com.tobias.web.liquidacion;

import com.tobias.model.EstadoPropuesta;
import com.tobias.model.LiquidacionPropuesta;
import com.tobias.model.Usuario;
import com.tobias.service.AuthService;
import com.tobias.service.LiquidacionService;
import com.tobias.web.config.OAuth2LoginSuccessHandler;
import com.tobias.web.config.SecurityConfig;
import com.tobias.web.security.AdminGuard;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.NoSuchElementException;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Slice web con la seguridad real de la app; servicio y AuthService simulados. */
@WebMvcTest
class LiquidacionControllerTest {

  // La app usa @ComponentScan explícito, que ignora el filtro de @WebMvcTest; se arma el contexto a mano.
  @Configuration
  @Import({LiquidacionController.class, SecurityConfig.class, OAuth2LoginSuccessHandler.class, AdminGuard.class})
  static class Config {}

  @Autowired MockMvc mvc;
  @MockBean LiquidacionService service;
  @MockBean AuthService authService;

  private static Usuario usuario(String email, String rol) {
    Usuario u = new Usuario();
    u.setEmail(email);
    u.setRol(rol);
    u.setActivo(true);
    return u;
  }

  @Test
  void sinSesionNoAccede() throws Exception {
    mvc.perform(get("/api/liquidaciones")).andExpect(status().is3xxRedirection());
    verifyNoInteractions(service);
  }

  @Test
  void usuarioComunRecibe403() throws Exception {
    when(authService.buscarPorEmail("op@farmacia.com")).thenReturn(usuario("op@farmacia.com", "USUARIO"));
    mvc.perform(get("/api/liquidaciones").with(user("op@farmacia.com"))).andExpect(status().isForbidden());
    mvc.perform(post("/api/liquidaciones/1/aprobar").with(user("op@farmacia.com"))).andExpect(status().isForbidden());
    mvc.perform(post("/api/liquidaciones/1/rechazar").with(user("op@farmacia.com"))).andExpect(status().isForbidden());
    verifyNoInteractions(service);
  }

  @Test
  void adminListaYAprueba() throws Exception {
    when(authService.buscarPorEmail("admin@farmacia.com")).thenReturn(usuario("admin@farmacia.com", "ADMINISTRADOR"));
    LiquidacionPropuesta p = new LiquidacionPropuesta();
    p.setId(5);
    p.setEstado(EstadoPropuesta.APROBADA);
    when(service.listarPendientes()).thenReturn(List.of(new LiquidacionPropuesta()));
    when(service.aprobar(5, "admin@farmacia.com")).thenReturn(p);

    mvc.perform(get("/api/liquidaciones").with(user("admin@farmacia.com")))
        .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
    mvc.perform(post("/api/liquidaciones/5/aprobar").with(user("admin@farmacia.com")))
        .andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("APROBADA"));
  }

  @Test
  void usuarioComunNoVeResumenNiGenera() throws Exception {
    when(authService.buscarPorEmail("op@farmacia.com")).thenReturn(usuario("op@farmacia.com", "USUARIO"));
    mvc.perform(get("/api/liquidaciones/resumen").with(user("op@farmacia.com"))).andExpect(status().isForbidden());
    mvc.perform(post("/api/liquidaciones/generar").with(user("op@farmacia.com"))).andExpect(status().isForbidden());
    verifyNoInteractions(service);
  }

  @Test
  void adminFiltraPorEstadoYValidaElParametro() throws Exception {
    when(authService.buscarPorEmail("admin@farmacia.com")).thenReturn(usuario("admin@farmacia.com", "ADMINISTRADOR"));
    when(service.listar(EstadoPropuesta.APROBADA)).thenReturn(List.of());
    mvc.perform(get("/api/liquidaciones?estado=aprobada").with(user("admin@farmacia.com"))).andExpect(status().isOk());
    verify(service).listar(EstadoPropuesta.APROBADA);
    mvc.perform(get("/api/liquidaciones?estado=CUALQUIERA").with(user("admin@farmacia.com"))).andExpect(status().isBadRequest());
  }

  @Test
  void adminRecibe404y409() throws Exception {
    when(authService.buscarPorEmail("admin@farmacia.com")).thenReturn(usuario("admin@farmacia.com", "ADMINISTRADOR"));
    when(service.rechazar(eq(99), anyString())).thenThrow(new NoSuchElementException("No existe la propuesta 99"));
    when(service.rechazar(eq(7), anyString())).thenThrow(new IllegalStateException("ya no está PENDIENTE"));
    mvc.perform(post("/api/liquidaciones/99/rechazar").with(user("admin@farmacia.com"))).andExpect(status().isNotFound());
    mvc.perform(post("/api/liquidaciones/7/rechazar").with(user("admin@farmacia.com"))).andExpect(status().isConflict());
  }
}
