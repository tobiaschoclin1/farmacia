package com.tobias.web.security;

import com.tobias.model.Usuario;
import com.tobias.service.AuthService;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.stereotype.Component;

/**
 * Verifica que el usuario autenticado tenga rol ADMINISTRADOR consultando la base,
 * así funciona igual para login por formulario (principal = email) y por Google (atributo email).
 */
@Component
public class AdminGuard {

  public static final String ROL_ADMIN = "ADMINISTRADOR";

  private final AuthService authService;

  public AdminGuard(AuthService authService) {
    this.authService = authService;
  }

  /** Email del usuario autenticado, o null. */
  public String emailDe(Authentication auth) {
    if (auth == null || !auth.isAuthenticated()) return null;
    if (auth.getPrincipal() instanceof OAuth2User oauth) {
      Object email = oauth.getAttribute("email");
      return email != null ? email.toString() : null;
    }
    return auth.getName();
  }

  public boolean esAdmin(Authentication auth) {
    String email = emailDe(auth);
    if (email == null) return false;
    Usuario u = authService.buscarPorEmail(email);
    return u != null && Boolean.TRUE.equals(u.getActivo()) && ROL_ADMIN.equals(u.getRol());
  }
}
