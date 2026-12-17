-- V9: costos y proveedores en lotes + propuestas del agente de liquidación de vencimientos.
-- El agente solo PROPONE acciones; ninguna propuesta modifica stock ni precios.

-- 1) Proveedores
CREATE TABLE IF NOT EXISTS proveedores (
  id     SERIAL PRIMARY KEY,
  nombre VARCHAR(255) NOT NULL UNIQUE,
  cuit   VARCHAR(20),
  email  VARCHAR(255),
  activo BOOLEAN NOT NULL DEFAULT TRUE
);

-- 2) Acuerdo de devolución por proveedor: acepta devolver lotes a los que les queden
--    al menos dias_minimos_restantes días de vida, y reintegra porcentaje_reintegro del costo.
CREATE TABLE IF NOT EXISTS proveedor_acuerdo_devolucion (
  id                      SERIAL PRIMARY KEY,
  proveedor_id            INTEGER NOT NULL UNIQUE,
  dias_minimos_restantes  INTEGER NOT NULL CHECK (dias_minimos_restantes >= 0),
  porcentaje_reintegro    NUMERIC(5,2) NOT NULL CHECK (porcentaje_reintegro > 0 AND porcentaje_reintegro <= 100),
  activo                  BOOLEAN NOT NULL DEFAULT TRUE,
  FOREIGN KEY (proveedor_id) REFERENCES proveedores(id) ON DELETE CASCADE
);

-- 3) Costo y proveedor por lote (nullable: los lotes cargados sin estos datos siguen funcionando)
ALTER TABLE lotes ADD COLUMN IF NOT EXISTS costo_unitario NUMERIC(12,2);
ALTER TABLE lotes ADD COLUMN IF NOT EXISTS proveedor_id INTEGER REFERENCES proveedores(id) ON DELETE SET NULL;
CREATE INDEX IF NOT EXISTS idx_lotes_proveedor ON lotes(proveedor_id);

-- 4) Datos de ejemplo (valores aleatorios)
INSERT INTO proveedores (nombre, cuit, email) VALUES
  ('Droguería del Sur',        '30-71234567-1', 'pedidos@drogueriadelsur.example'),
  ('Distribuidora Andina',     '30-70987654-3', 'ventas@andina.example'),
  ('Laboratorios Río Plata',   '30-69876543-5', 'comercial@rioplata.example'),
  ('Farmadistribución Centro', '30-68765432-7', 'atencion@farmacentro.example')
ON CONFLICT (nombre) DO NOTHING;

INSERT INTO proveedor_acuerdo_devolucion (proveedor_id, dias_minimos_restantes, porcentaje_reintegro)
SELECT id, 20, 80.00 FROM proveedores WHERE nombre = 'Droguería del Sur'
ON CONFLICT (proveedor_id) DO NOTHING;

INSERT INTO proveedor_acuerdo_devolucion (proveedor_id, dias_minimos_restantes, porcentaje_reintegro)
SELECT id, 45, 60.00 FROM proveedores WHERE nombre = 'Laboratorios Río Plata'
ON CONFLICT (proveedor_id) DO NOTHING;

-- Proveedor aleatorio por lote (la subconsulta referencia lotes.id para que se evalúe por fila)
UPDATE lotes SET proveedor_id = (
  SELECT pr.id FROM proveedores pr WHERE pr.id <> -lotes.id ORDER BY random() LIMIT 1
) WHERE proveedor_id IS NULL;

-- Costo aleatorio entre 50,00 y 5.000,00 por unidad base
UPDATE lotes SET costo_unitario = ROUND((50 + random() * 4950)::numeric, 2)
WHERE costo_unitario IS NULL;

-- 5) Propuestas del agente de liquidación
CREATE TABLE IF NOT EXISTS liquidacion_propuesta (
  id                       SERIAL PRIMARY KEY,
  lote_id                  INTEGER NOT NULL,
  producto_id              INTEGER NOT NULL,
  fecha_generacion         TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  fecha_vencimiento        DATE NOT NULL,
  dias_para_vencer         INTEGER NOT NULL,
  stock_lote               INTEGER NOT NULL,
  demanda_diaria           NUMERIC(12,4) NOT NULL,
  unidades_vendibles       INTEGER NOT NULL,
  unidades_sobrantes       INTEGER NOT NULL,
  costo_unitario           NUMERIC(12,2),
  valor_sobrante           NUMERIC(14,2),
  accion                   VARCHAR(20) NOT NULL CHECK (accion IN ('PROMOCION','DEVOLUCION','BAJA')),
  detalle_accion           TEXT,
  plan_promocion           TEXT,             -- tramos: descuento|desde|hasta|unidades;...
  proveedor_id             INTEGER,
  motivo                   TEXT NOT NULL,
  perdida_evitada          NUMERIC(14,2),
  estado                   VARCHAR(20) NOT NULL DEFAULT 'PENDIENTE'
                           CHECK (estado IN ('PENDIENTE','APROBADA','RECHAZADA','EJECUTADA')),
  resuelto_por             VARCHAR(255),
  fecha_resolucion         TIMESTAMP,
  FOREIGN KEY (lote_id)      REFERENCES lotes(id)       ON DELETE CASCADE,
  FOREIGN KEY (producto_id)  REFERENCES productos(id)   ON DELETE CASCADE,
  FOREIGN KEY (proveedor_id) REFERENCES proveedores(id) ON DELETE SET NULL
);

CREATE INDEX IF NOT EXISTS idx_liq_estado ON liquidacion_propuesta(estado);
CREATE INDEX IF NOT EXISTS idx_liq_lote   ON liquidacion_propuesta(lote_id);
