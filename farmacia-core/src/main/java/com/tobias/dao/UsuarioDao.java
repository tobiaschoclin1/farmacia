package com.tobias.dao;

import com.tobias.model.Usuario;

import java.sql.*;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class UsuarioDao {

    private final com.tobias.db.ConnectionProvider connections;

    /** Usa la conexión por defecto (variables de entorno o SQLite local). */
    public UsuarioDao() {
        this(com.tobias.db.Db::get);
    }

    /** @param connections fuente de conexiones (en la web, el DataSource de Spring) */
    public UsuarioDao(com.tobias.db.ConnectionProvider connections) {
        this.connections = connections;
    }


    public Usuario guardar(Usuario usuario) throws Exception {
        String sql = "INSERT INTO usuarios (nombre, email, password, google_id, rol, activo, fecha_creacion) " +
                    "VALUES (?, ?, ?, ?, ?, ?, ?)";

        try (Connection conn = connections.get();
             PreparedStatement stmt = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {

            stmt.setString(1, usuario.getNombre());
            stmt.setString(2, usuario.getEmail());
            stmt.setString(3, usuario.getPassword());
            stmt.setString(4, usuario.getGoogleId());
            stmt.setString(5, usuario.getRol());
            stmt.setBoolean(6, usuario.getActivo());
            com.tobias.util.DatabaseDialect.setTimestamp(conn, stmt, 7,
                    usuario.getFechaCreacion() != null ? usuario.getFechaCreacion() : LocalDateTime.now());

            int affectedRows = stmt.executeUpdate();

            if (affectedRows == 0) {
                throw new SQLException("Error al crear usuario, no se afectaron filas");
            }

            try (ResultSet generatedKeys = stmt.getGeneratedKeys()) {
                if (generatedKeys.next()) {
                    usuario.setId(generatedKeys.getLong(1));
                } else {
                    throw new SQLException("Error al crear usuario, no se obtuvo el ID");
                }
            }
        }

        return usuario;
    }

    public Optional<Usuario> buscarPorEmail(String email) throws Exception {
        String sql = "SELECT id, nombre, email, password, google_id, rol, activo, fecha_creacion, ultimo_acceso " +
                    "FROM usuarios WHERE email = ?";

        try (Connection conn = connections.get();
             PreparedStatement stmt = conn.prepareStatement(sql)) {

            stmt.setString(1, email);

            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapearUsuario(rs));
                }
            }
        }

        return Optional.empty();
    }

    public Optional<Usuario> buscarPorId(Long id) throws Exception {
        String sql = "SELECT id, nombre, email, password, google_id, rol, activo, fecha_creacion, ultimo_acceso " +
                    "FROM usuarios WHERE id = ?";

        try (Connection conn = connections.get();
             PreparedStatement stmt = conn.prepareStatement(sql)) {

            stmt.setLong(1, id);

            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapearUsuario(rs));
                }
            }
        }

        return Optional.empty();
    }

    public boolean existeEmail(String email) throws Exception {
        String sql = "SELECT COUNT(*) FROM usuarios WHERE email = ?";

        try (Connection conn = connections.get();
             PreparedStatement stmt = conn.prepareStatement(sql)) {

            stmt.setString(1, email);

            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt(1) > 0;
                }
            }
        }

        return false;
    }

    public void actualizarUltimoAcceso(Long id) throws Exception {
        String sql = "UPDATE usuarios SET ultimo_acceso = ? WHERE id = ?";

        try (Connection conn = connections.get();
             PreparedStatement stmt = conn.prepareStatement(sql)) {

            com.tobias.util.DatabaseDialect.setTimestamp(conn, stmt, 1, LocalDateTime.now());
            stmt.setLong(2, id);

            stmt.executeUpdate();
        }
    }

    public void actualizar(Usuario usuario) throws Exception {
        String sql = "UPDATE usuarios SET nombre = ?, email = ?, rol = ?, activo = ? WHERE id = ?";

        try (Connection conn = connections.get();
             PreparedStatement stmt = conn.prepareStatement(sql)) {

            stmt.setString(1, usuario.getNombre());
            stmt.setString(2, usuario.getEmail());
            stmt.setString(3, usuario.getRol());
            stmt.setBoolean(4, usuario.getActivo());
            stmt.setLong(5, usuario.getId());

            stmt.executeUpdate();
        }
    }

    public void cambiarPassword(Long id, String nuevoPassword) throws Exception {
        String sql = "UPDATE usuarios SET password = ? WHERE id = ?";

        try (Connection conn = connections.get();
             PreparedStatement stmt = conn.prepareStatement(sql)) {

            stmt.setString(1, nuevoPassword);
            stmt.setLong(2, id);

            stmt.executeUpdate();
        }
    }

    public void vincularGoogleId(Long id, String googleId) throws Exception {
        String sql = "UPDATE usuarios SET google_id = ? WHERE id = ?";

        try (Connection conn = connections.get();
             PreparedStatement stmt = conn.prepareStatement(sql)) {

            stmt.setString(1, googleId);
            stmt.setLong(2, id);

            stmt.executeUpdate();
        }
    }

    public List<Usuario> listarTodos() throws Exception {
        String sql = "SELECT id, nombre, email, password, google_id, rol, activo, fecha_creacion, ultimo_acceso " +
                    "FROM usuarios ORDER BY fecha_creacion DESC";

        List<Usuario> usuarios = new ArrayList<>();

        try (Connection conn = connections.get();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {

            while (rs.next()) {
                usuarios.add(mapearUsuario(rs));
            }
        }

        return usuarios;
    }

    private Usuario mapearUsuario(ResultSet rs) throws SQLException {
        Usuario usuario = new Usuario();
        usuario.setId(rs.getLong("id"));
        usuario.setNombre(rs.getString("nombre"));
        usuario.setEmail(rs.getString("email"));
        usuario.setPassword(rs.getString("password"));
        usuario.setGoogleId(rs.getString("google_id"));
        usuario.setRol(rs.getString("rol"));
        usuario.setActivo(rs.getBoolean("activo"));

        usuario.setFechaCreacion(leerFechaHora(rs, "fecha_creacion"));
        usuario.setUltimoAcceso(leerFechaHora(rs, "ultimo_acceso"));

        return usuario;
    }

    /** Lee fecha y hora tanto de PostgreSQL (TIMESTAMP) como de SQLite (texto o milisegundos). */
    private static LocalDateTime leerFechaHora(ResultSet rs, String columna) throws SQLException {
        Object v = rs.getObject(columna);
        if (v == null) return null;
        if (v instanceof Timestamp t) return t.toLocalDateTime();
        if (v instanceof Number n) {
            return LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(n.longValue()), java.time.ZoneId.systemDefault());
        }
        String s = v.toString().trim().replace('T', ' ');
        try {
            if (s.length() == 10) return java.time.LocalDate.parse(s).atStartOfDay();
            return LocalDateTime.parse(s.length() > 19 ? s.substring(0, 19) : s,
                    java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
        } catch (java.time.format.DateTimeParseException e) {
            return null;
        }
    }
}
