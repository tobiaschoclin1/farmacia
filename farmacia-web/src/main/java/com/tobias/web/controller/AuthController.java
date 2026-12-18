package com.tobias.web.controller;

import com.tobias.model.Usuario;
import com.tobias.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.web.bind.annotation.*;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private static final Logger logger = LoggerFactory.getLogger(AuthController.class);
    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/registro")
    public ResponseEntity<Map<String, Object>> registro(@RequestBody RegistroRequest request) {
        Map<String, Object> response = new HashMap<>();

        try {
            logger.info("Intento de registro para email: {}", request.getEmail());
            Usuario usuario = authService.registrar(
                request.getNombre(),
                request.getEmail(),
                request.getPassword()
            );

            response.put("success", true);
            response.put("message", "Usuario registrado exitosamente");
            response.put("userId", usuario.getId());

            logger.info("Registro exitoso para usuario: {}", usuario.getEmail());
            return ResponseEntity.ok(response);

        } catch (IllegalArgumentException e) {
            logger.warn("Error de validación en registro para {}: {}", request.getEmail(), e.getMessage());
            response.put("success", false);
            response.put("error", e.getMessage());
            return ResponseEntity.badRequest().body(response);

        } catch (Exception e) {
            logger.error("Error interno al procesar registro para {}: ", request.getEmail(), e);
            response.put("success", false);
            response.put("error", "Error interno del servidor: " + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    @GetMapping("/me")
    public ResponseEntity<Map<String, Object>> getCurrentUser() {
        Map<String, Object> response = new HashMap<>();

        try {
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();

            // Verificar si hay autenticación y no es anónima
            if (authentication == null || !authentication.isAuthenticated() ||
                authentication.getPrincipal().equals("anonymousUser")) {
                response.put("authenticated", false);
                return ResponseEntity.ok(response);
            }

            // Obtener email del principal (puede ser String o OAuth2User)
            String email;
            if (authentication.getPrincipal() instanceof org.springframework.security.oauth2.core.user.OAuth2User) {
                org.springframework.security.oauth2.core.user.OAuth2User oAuth2User =
                    (org.springframework.security.oauth2.core.user.OAuth2User) authentication.getPrincipal();
                email = oAuth2User.getAttribute("email");
            } else {
                email = authentication.getName();
            }

            // Buscar usuario por email
            Usuario usuario = authService.buscarPorEmail(email);

            if (usuario == null) {
                response.put("authenticated", false);
                return ResponseEntity.ok(response);
            }

            Map<String, Object> userData = new HashMap<>();
            userData.put("id", usuario.getId());
            userData.put("nombre", usuario.getNombre());
            userData.put("email", usuario.getEmail());
            userData.put("rol", usuario.getRol());
            userData.put("tienePassword", authService.tienePassword(usuario));
            userData.put("google", usuario.getGoogleId() != null && !usuario.getGoogleId().isBlank());
            userData.put("fechaCreacion", usuario.getFechaCreacion() != null ? usuario.getFechaCreacion().toString() : null);
            userData.put("ultimoAcceso", usuario.getUltimoAcceso() != null ? usuario.getUltimoAcceso().toString() : null);

            response.put("authenticated", true);
            response.put("user", userData);

            return ResponseEntity.ok(response);

        } catch (Exception e) {
            logger.error("Error al obtener usuario actual: ", e);
            response.put("authenticated", false);
            return ResponseEntity.ok(response);
        }
    }

    @PostMapping("/login")
    public ResponseEntity<Map<String, Object>> login(@RequestBody LoginRequest request, HttpServletRequest httpRequest) {
        Map<String, Object> response = new HashMap<>();

        try {
            logger.info("Intento de login para email: {}", request.getEmail());
            Usuario usuario = authService.login(request.getEmail(), request.getPassword());

            // Crear autenticación de Spring Security
            Authentication authentication = new UsernamePasswordAuthenticationToken(
                usuario.getEmail(),
                null,
                Collections.singletonList(new SimpleGrantedAuthority("ROLE_" + usuario.getRol()))
            );

            // Establecer en el contexto de seguridad
            SecurityContext securityContext = SecurityContextHolder.createEmptyContext();
            securityContext.setAuthentication(authentication);
            SecurityContextHolder.setContext(securityContext);

            // Guardar en la sesión HTTP
            HttpSession session = httpRequest.getSession(true);
            session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, securityContext);

            Map<String, Object> userData = new HashMap<>();
            userData.put("id", usuario.getId());
            userData.put("nombre", usuario.getNombre());
            userData.put("email", usuario.getEmail());
            userData.put("rol", usuario.getRol());

            response.put("success", true);
            response.put("user", userData);

            logger.info("Login exitoso para usuario: {} con sesión creada", usuario.getEmail());
            return ResponseEntity.ok(response);

        } catch (IllegalArgumentException e) {
            logger.warn("Error de autenticación para {}: {}", request.getEmail(), e.getMessage());
            response.put("success", false);
            response.put("error", e.getMessage());
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);

        } catch (Exception e) {
            logger.error("Error interno al procesar login para {}: ", request.getEmail(), e);
            response.put("success", false);
            response.put("error", "Error interno del servidor: " + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    /** Usuario autenticado (formulario o Google), o null. */
    private Usuario usuarioActual() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getPrincipal())) return null;
        String email = auth.getPrincipal() instanceof org.springframework.security.oauth2.core.user.OAuth2User o
                ? o.getAttribute("email") : auth.getName();
        return email == null ? null : authService.buscarPorEmail(email);
    }

    @PutMapping("/perfil")
    public ResponseEntity<Map<String, Object>> actualizarPerfil(@RequestBody Map<String, String> body) {
        Usuario u = usuarioActual();
        if (u == null) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "No autenticado"));
        try {
            Usuario act = authService.actualizarNombre(u.getId(), body.get("nombre"));
            return ResponseEntity.ok(Map.of("success", true, "nombre", act.getNombre()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            logger.error("Error al actualizar perfil", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("error", "No se pudo guardar el perfil"));
        }
    }

    @PostMapping("/password")
    public ResponseEntity<Map<String, Object>> cambiarPassword(@RequestBody Map<String, String> body) {
        Usuario u = usuarioActual();
        if (u == null) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "No autenticado"));
        try {
            authService.cambiarPassword(u.getId(), body.get("actual"), body.get("nueva"));
            return ResponseEntity.ok(Map.of("success", true));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            logger.error("Error al cambiar contraseña", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("error", "No se pudo cambiar la contraseña"));
        }
    }

    // DTOs
    static class RegistroRequest {
        private String nombre;
        private String email;
        private String password;

        public String getNombre() { return nombre; }
        public void setNombre(String nombre) { this.nombre = nombre; }
        public String getEmail() { return email; }
        public void setEmail(String email) { this.email = email; }
        public String getPassword() { return password; }
        public void setPassword(String password) { this.password = password; }
    }

    static class LoginRequest {
        private String email;
        private String password;

        public String getEmail() { return email; }
        public void setEmail(String email) { this.email = email; }
        public String getPassword() { return password; }
        public void setPassword(String password) { this.password = password; }
    }
}
