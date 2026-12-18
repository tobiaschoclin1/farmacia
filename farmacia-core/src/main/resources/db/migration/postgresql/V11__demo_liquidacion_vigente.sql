-- Datos de demostración vigentes para el agente de liquidación.
-- Los lotes de demo de V5 (y los de V8) tenían fechas fijas que ya pasaron: todo salía como "baja".
-- Acá se recalculan las fechas respecto del día en que corre la migración, se fija el proveedor
-- de cada lote de demo y se cargan ventas (SALIDA) de los últimos 90 días, para que el agente
-- muestre promociones, devoluciones, bajas y lotes que se venden solos.
-- No cambia stock: las ventas son historial previo al stock actual. Fechas en hora de Buenos Aires,
-- como el agente.

CREATE TABLE demo_liq_escenario (
  codigo     VARCHAR(20) NOT NULL,
  rol        VARCHAR(10) NOT NULL,   -- proximo | vencido | v8
  dias       INTEGER     NOT NULL,   -- días hasta el vencimiento (negativo = ya vencido)
  proveedor  VARCHAR(120),
  ventas_90  INTEGER     NOT NULL    -- unidades vendidas del producto en los últimos 90 días
);

INSERT INTO demo_liq_escenario (codigo, rol, dias, proveedor, ventas_90) VALUES
  ('7501001234576', 'proximo',  8, 'Farmadistribución Centro', 450),  -- promoción
  ('7501001234577', 'proximo', 24, 'Droguería del Sur',        270),  -- devolución
  ('7501001234578', 'proximo', 15, 'Distribuidora Andina',     540),  -- promoción
  ('7501001234579', 'proximo', 27, 'Droguería del Sur',        180),  -- devolución
  ('7501001234580', 'proximo', 20, 'Laboratorios Río Plata',   360),  -- promoción (el acuerdo pide 45 días)
  ('7501001234581', 'proximo', 28, 'Farmadistribución Centro', 720),  -- se vende solo
  ('7501001234582', 'proximo', 12, 'Distribuidora Andina',     630),  -- promoción
  ('7501001234583', 'proximo',  4, 'Farmadistribución Centro',   0),  -- baja (sin demanda)
  ('7501001234584', 'proximo', 21, 'Droguería del Sur',        450),  -- devolución
  ('7501001234585', 'proximo', 18, 'Droguería del Sur',        450),  -- promoción (faltan días para devolver)
  ('7501001234586', 'proximo', 25, 'Distribuidora Andina',     900),  -- se vende solo
  ('7501001234587', 'proximo', 10, 'Laboratorios Río Plata',   810),  -- promoción
  ('7501001234588', 'proximo', 30, 'Farmadistribución Centro', 270),  -- promoción
  ('7501001234589', 'proximo',  6, 'Distribuidora Andina',     180),  -- promoción
  ('7501001234590', 'proximo', 60, 'Farmadistribución Centro',   0),  -- fuera del horizonte
  ('7501001234576', 'vencido', -3, NULL, 0),                          -- bajas: ya vencidos
  ('7501001234577', 'vencido', -6, NULL, 0),
  ('7501001234578', 'vencido', -10, NULL, 0),
  ('7501001234579', 'vencido', -1, NULL, 0),
  ('7501001234570', 'v8',      12, NULL, 360),                        -- vencen pronto pero se venden
  ('7501001234572', 'v8',      25, NULL, 180),
  ('7501001234581', 'v8',       5, NULL,   0);                        -- Cetirizina: ventas ya cargadas arriba

-- Lote de cada escenario. V5: lotes con fechas de 2026 (el más nuevo de cada producto es "proximo",
-- el anterior "vencido"). V8: lotes cargados después, que vencían a menos de 120 días.
CREATE TABLE demo_liq_lote AS
SELECT e.*, x.lote_id
FROM demo_liq_escenario e
JOIN (
  SELECT l.id AS lote_id, p.codigo_barra,
         CASE ROW_NUMBER() OVER (PARTITION BY l.producto_id ORDER BY l.fecha_vencimiento DESC)
           WHEN 1 THEN 'proximo' ELSE 'vencido' END AS rol
  FROM lotes l JOIN productos p ON p.id = l.producto_id
  WHERE l.fecha_lote < DATE '2026-06-01' AND l.fecha_vencimiento BETWEEN DATE '2026-01-01' AND DATE '2026-06-30'
  UNION ALL
  SELECT l.id, p.codigo_barra, 'v8'
  FROM lotes l JOIN productos p ON p.id = l.producto_id
  WHERE p.codigo_barra IN ('7501001234570', '7501001234572', '7501001234581')
    AND l.fecha_lote >= DATE '2026-06-01'
    AND l.fecha_vencimiento < l.fecha_lote + 120
) x ON x.codigo_barra = e.codigo AND x.rol = e.rol;

UPDATE lotes SET
  fecha_vencimiento = (now() AT TIME ZONE 'America/Argentina/Buenos_Aires')::date + (SELECT d.dias FROM demo_liq_lote d WHERE d.lote_id = lotes.id),
  fecha_lote = (now() AT TIME ZONE 'America/Argentina/Buenos_Aires')::date - (CASE WHEN (SELECT d.rol FROM demo_liq_lote d WHERE d.lote_id = lotes.id) = 'vencido'
                                    THEN 150 ELSE 100 END)
WHERE id IN (SELECT lote_id FROM demo_liq_lote);

UPDATE lotes SET proveedor_id = (
  SELECT pr.id FROM demo_liq_lote d JOIN proveedores pr ON pr.nombre = d.proveedor WHERE d.lote_id = lotes.id)
WHERE id IN (SELECT lote_id FROM demo_liq_lote WHERE proveedor IS NOT NULL);

-- Ventas de los últimos 90 días, en tres salidas por producto (hace 12, 41 y 73 días).
INSERT INTO movimientos_stock (tipo, usuario, producto_id, lote_id, cantidad_base, motivo, fecha_hora)
SELECT 'SALIDA', 'demo', l.producto_id, d.lote_id,
       d.ventas_90 / 3 + CASE WHEN t.n = 1 THEN d.ventas_90 % 3 ELSE 0 END,
       'Venta (demo)', (now() AT TIME ZONE 'America/Argentina/Buenos_Aires') - make_interval(days => t.hace)
FROM demo_liq_lote d
JOIN lotes l ON l.id = d.lote_id
CROSS JOIN (VALUES (1, 12), (2, 41), (3, 73)) AS t(n, hace)
WHERE d.ventas_90 > 0;

-- Las propuestas viejas de estos lotes ya no aplican: el agente las vuelve a generar.
DELETE FROM liquidacion_propuesta WHERE lote_id IN (SELECT lote_id FROM demo_liq_lote);

DROP TABLE demo_liq_lote;
DROP TABLE demo_liq_escenario;
