-- V10: configuración del sistema guardada en la base (antes la pantalla no persistía nada).
CREATE TABLE IF NOT EXISTS configuracion (
  clave VARCHAR(100) PRIMARY KEY,
  valor TEXT
);

INSERT INTO configuracion (clave, valor) VALUES
  ('farmacia.nombre', 'Farmacia Principal'),
  ('farmacia.direccion', ''),
  ('farmacia.telefono', ''),
  ('alertas.dias_vencimiento', '30'),
  ('alertas.stock_bajo', 'true'),
  ('stock.minimo_default', '10')
ON CONFLICT (clave) DO NOTHING;
