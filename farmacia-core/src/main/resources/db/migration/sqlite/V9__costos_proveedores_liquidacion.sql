-- V9: costos y proveedores en lotes + propuestas del agente de liquidación de vencimientos.
-- El agente solo PROPONE acciones; ninguna propuesta modifica stock ni precios.
-- (En SQLite no existe V8: Flyway acepta el salto de versión.)

-- 1) Proveedores
CREATE TABLE IF NOT EXISTS proveedores (
  id     INTEGER PRIMARY KEY AUTOINCREMENT,
  nombre TEXT NOT NULL UNIQUE,
  cuit   TEXT,
  email  TEXT,
  activo INTEGER NOT NULL DEFAULT 1
);

-- 2) Acuerdo de devolución por proveedor: acepta devolver lotes a los que les queden
--    al menos dias_minimos_restantes días de vida, y reintegra porcentaje_reintegro del costo.
CREATE TABLE IF NOT EXISTS proveedor_acuerdo_devolucion (
  id                      INTEGER PRIMARY KEY AUTOINCREMENT,
  proveedor_id            INTEGER NOT NULL UNIQUE,
  dias_minimos_restantes  INTEGER NOT NULL CHECK (dias_minimos_restantes >= 0),
  porcentaje_reintegro    NUMERIC NOT NULL CHECK (porcentaje_reintegro > 0 AND porcentaje_reintegro <= 100),
  activo                  INTEGER NOT NULL DEFAULT 1,
  FOREIGN KEY (proveedor_id) REFERENCES proveedores(id) ON DELETE CASCADE
);

-- 3) Costo y proveedor por lote (nullable: los lotes cargados sin estos datos siguen funcionando)
ALTER TABLE lotes ADD COLUMN costo_unitario NUMERIC;
ALTER TABLE lotes ADD COLUMN proveedor_id INTEGER REFERENCES proveedores(id) ON DELETE SET NULL;
CREATE INDEX IF NOT EXISTS idx_lotes_proveedor ON lotes(proveedor_id);

-- 4) Datos de ejemplo (valores aleatorios)
INSERT OR IGNORE INTO proveedores (nombre, cuit, email) VALUES
  ('Droguería del Sur',        '30-71234567-1', 'pedidos@drogueriadelsur.example'),
  ('Distribuidora Andina',     '30-70987654-3', 'ventas@andina.example'),
  ('Laboratorios Río Plata',   '30-69876543-5', 'comercial@rioplata.example'),
  ('Farmadistribución Centro', '30-68765432-7', 'atencion@farmacentro.example');

INSERT OR IGNORE INTO proveedor_acuerdo_devolucion (proveedor_id, dias_minimos_restantes, porcentaje_reintegro)
SELECT id, 20, 80.00 FROM proveedores WHERE nombre = 'Droguería del Sur';

INSERT OR IGNORE INTO proveedor_acuerdo_devolucion (proveedor_id, dias_minimos_restantes, porcentaje_reintegro)
SELECT id, 45, 60.00 FROM proveedores WHERE nombre = 'Laboratorios Río Plata';

-- Proveedor aleatorio por lote (la subconsulta referencia lotes.id para que se evalúe por fila)
UPDATE lotes SET proveedor_id = (
  SELECT pr.id FROM proveedores pr WHERE pr.id <> -lotes.id ORDER BY random() LIMIT 1
) WHERE proveedor_id IS NULL;

-- Costo aleatorio entre 50,00 y 5.000,00 por unidad base
UPDATE lotes SET costo_unitario = ROUND(50 + (ABS(random()) % 495001) / 100.0, 2)
WHERE costo_unitario IS NULL;

-- 5) Propuestas del agente de liquidación
CREATE TABLE IF NOT EXISTS liquidacion_propuesta (
  id                       INTEGER PRIMARY KEY AUTOINCREMENT,
  lote_id                  INTEGER NOT NULL,
  producto_id              INTEGER NOT NULL,
  fecha_generacion         TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
  fecha_vencimiento        TEXT NOT NULL,
  dias_para_vencer         INTEGER NOT NULL,
  stock_lote               INTEGER NOT NULL,
  demanda_diaria           NUMERIC NOT NULL,
  unidades_vendibles       INTEGER NOT NULL,
  unidades_sobrantes       INTEGER NOT NULL,
  costo_unitario           NUMERIC,
  valor_sobrante           NUMERIC,
  accion                   TEXT NOT NULL CHECK (accion IN ('PROMOCION','DEVOLUCION','BAJA')),
  detalle_accion           TEXT,
  plan_promocion           TEXT,             -- tramos: descuento|desde|hasta|unidades;...
  proveedor_id             INTEGER,
  motivo                   TEXT NOT NULL,
  perdida_evitada          NUMERIC,
  estado                   TEXT NOT NULL DEFAULT 'PENDIENTE'
                           CHECK (estado IN ('PENDIENTE','APROBADA','RECHAZADA','EJECUTADA')),
  resuelto_por             TEXT,
  fecha_resolucion         TEXT,
  FOREIGN KEY (lote_id)      REFERENCES lotes(id)       ON DELETE CASCADE,
  FOREIGN KEY (producto_id)  REFERENCES productos(id)   ON DELETE CASCADE,
  FOREIGN KEY (proveedor_id) REFERENCES proveedores(id) ON DELETE SET NULL
);

CREATE INDEX IF NOT EXISTS idx_liq_estado ON liquidacion_propuesta(estado);
CREATE INDEX IF NOT EXISTS idx_liq_lote   ON liquidacion_propuesta(lote_id);
