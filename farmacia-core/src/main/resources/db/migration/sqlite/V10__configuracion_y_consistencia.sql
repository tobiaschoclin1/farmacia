-- V10: configuración del sistema + correcciones de consistencia de datos en SQLite.

CREATE TABLE IF NOT EXISTS configuracion (
  clave TEXT PRIMARY KEY,
  valor TEXT
);

INSERT OR IGNORE INTO configuracion (clave, valor) VALUES
  ('farmacia.nombre', 'Farmacia Principal'),
  ('farmacia.direccion', ''),
  ('farmacia.telefono', ''),
  ('alertas.dias_vencimiento', '30'),
  ('alertas.stock_bajo', 'true'),
  ('stock.minimo_default', '10');

-- Fechas guardadas como milisegundos por el driver: pasarlas a texto ISO, como el resto.
UPDATE lotes SET fecha_vencimiento = date(fecha_vencimiento / 1000, 'unixepoch', 'localtime')
WHERE typeof(fecha_vencimiento) = 'integer';
UPDATE lotes SET fecha_lote = date(fecha_lote / 1000, 'unixepoch', 'localtime')
WHERE typeof(fecha_lote) = 'integer';

-- Stock de lotes inexistentes (V5 cargaba stock para un lote que no se creaba).
DELETE FROM stock_lote WHERE lote_id NOT IN (SELECT id FROM lotes);

-- Una sola fila de stock por lote (como en PostgreSQL): consolidar duplicados y exigir UNIQUE.
CREATE TABLE stock_lote_consolidado AS
  SELECT lote_id, SUM(cantidad_base) AS cantidad_base FROM stock_lote GROUP BY lote_id;
DELETE FROM stock_lote;
INSERT INTO stock_lote (lote_id, cantidad_base) SELECT lote_id, cantidad_base FROM stock_lote_consolidado;
DROP TABLE stock_lote_consolidado;
CREATE UNIQUE INDEX IF NOT EXISTS ux_stock_lote_lote ON stock_lote(lote_id);

-- Usuarios igual que en PostgreSQL (V7): google_id y contraseña opcional para cuentas de Google.
-- SQLite no puede quitar un NOT NULL con ALTER, así que se recrea la tabla conservando los datos.
CREATE TABLE usuarios_nueva (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    nombre TEXT NOT NULL,
    email TEXT NOT NULL UNIQUE,
    password TEXT,
    rol TEXT NOT NULL DEFAULT 'USUARIO',
    activo INTEGER NOT NULL DEFAULT 1,
    fecha_creacion TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    ultimo_acceso TIMESTAMP,
    google_id TEXT
);
INSERT INTO usuarios_nueva (id, nombre, email, password, rol, activo, fecha_creacion, ultimo_acceso)
  SELECT id, nombre, email, password, rol, activo, fecha_creacion, ultimo_acceso FROM usuarios;
DROP TABLE usuarios;
ALTER TABLE usuarios_nueva RENAME TO usuarios;
CREATE INDEX IF NOT EXISTS idx_usuarios_email ON usuarios(email);
CREATE INDEX IF NOT EXISTS idx_usuarios_rol ON usuarios(rol);
CREATE INDEX IF NOT EXISTS idx_usuarios_google_id ON usuarios(google_id);
