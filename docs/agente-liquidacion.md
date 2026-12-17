# Agente "Liquidación de vencimientos"

El agente **solo propone**. Genera filas en `liquidacion_propuesta` en estado `PENDIENTE`.
Aprobar o rechazar cambia únicamente el estado de la propuesta: no modifica stock ni precios.
Ejecutar una propuesta aprobada (y pasarla a `EJECUTADA`) queda para un ticket aparte.

## Qué hace

Para cada lote con stock > 0 que vence dentro de `N` días (o que ya venció):

1. **Demanda diaria** = suma de movimientos `SALIDA` del producto en los últimos 90 días / 90.
   Salidas negativas se toman como 0.
2. **Unidades vendibles antes de vencer** = demanda × días restantes, menos el stock de lotes del mismo
   producto que vencen antes (FEFO), acotado entre 0 y el stock del lote. Stock negativo: 0.
3. **Sobrante** = stock − vendibles, y su **valor a costo** = sobrante × `lotes.costo_unitario`.
4. **Acción** (la de mayor pérdida evitada):
   - `PROMOCION`: descuento escalonado 15 % / 30 % / 50 % en tres tramos iguales hasta el vencimiento,
     con demanda estimada ×1,3 / ×1,7 / ×2,2.
   - `DEVOLUCION`: si el proveedor del lote tiene acuerdo y al lote le quedan al menos
     `dias_minimos_restantes` días. Recupera sobrante × costo × `porcentaje_reintegro`.
   - `BAJA`: si nada de lo anterior recupera algo, o si el lote ya venció.

Cada propuesta guarda motivo (texto) y pérdida evitada estimada.

## Pérdida evitada

El esquema tiene costo pero no precio de venta, así que todo se valúa a costo:
una unidad vendida a precio normal recupera su costo; con descuento `d` recupera costo × (1 − d);
una unidad dada de baja recupera 0. La pérdida evitada es lo que la acción recupera frente a no hacer nada
(vender lo que se pueda a precio normal y dar de baja el resto). Por eso una promoción puede dar negativo
si solo descuenta unidades que se iban a vender igual; en ese caso no se propone.

## Configuración (`application.properties` / variables de entorno)

| Propiedad | Variable | Default |
|---|---|---|
| `farmacia.liquidacion.dias-horizonte` | `LIQUIDACION_DIAS_HORIZONTE` | 30 |
| `farmacia.liquidacion.ventana-demanda-dias` | `LIQUIDACION_VENTANA_DEMANDA_DIAS` | 90 |
| `farmacia.liquidacion.scheduler.enabled` | `LIQUIDACION_SCHEDULER_ENABLED` | true |
| `farmacia.liquidacion.scheduler.cron` | | `0 0 6 * * *` (06:00 Buenos Aires) |

## Pantalla

- **Liquidaciones** (`/liquidaciones`), en el menú Gestión, visible solo para administradores, con contador de pendientes.
  Indicadores (pendientes, valor en riesgo, pérdida evitada, unidades sobrantes), pestañas Pendientes / Aprobadas /
  Rechazadas, filtro por acción, orden, y una tarjeta por propuesta: proyección de ventas del lote, plan de descuentos
  por tramos, devolución o baja, y el motivo del agente. Aprobar y rechazar piden confirmación.
- **Dashboard**: aviso con la cantidad de propuestas pendientes y la pérdida evitada, con botón "Revisar".
- Textos en español e inglés (`liq.*` en `messages*.properties`).

## API (solo rol `ADMINISTRADOR`)

- `GET /api/liquidaciones`: propuestas `PENDIENTE`. Con `?estado=APROBADA|RECHAZADA|EJECUTADA`, el historial.
- `GET /api/liquidaciones/resumen`: totales para el tablero y el menú.
- `POST /api/liquidaciones/generar`: corre el análisis ahora (solo crea o actualiza propuestas pendientes).
- `POST /api/liquidaciones/{id}/aprobar` y `POST /api/liquidaciones/{id}/rechazar`:
  200 con la propuesta, 403 si no es admin, 404 si no existe, 409 si ya no está pendiente.

El rol se verifica contra la tabla `usuarios` en cada pedido, así funciona igual con login por formulario y con Google.

## Re-ejecución diaria

- Si el lote ya tiene una propuesta `PENDIENTE`, se actualizan sus números (no se duplica).
- Si ya tiene una `APROBADA`, `RECHAZADA` o `EJECUTADA`, no se vuelve a proponer: ya decidió una persona.

## Migración V9

`V9__costos_proveedores_liquidacion.sql` (PostgreSQL y SQLite):

- `proveedores` y `proveedor_acuerdo_devolucion` (un acuerdo por proveedor).
- `lotes.costo_unitario` y `lotes.proveedor_id`, ambos opcionales.
- Datos de ejemplo: 4 proveedores, 2 con acuerdo (20 días / 80 % y 45 días / 60 %),
  proveedor y costo (entre $50 y $5.000) aleatorios para los lotes existentes.
- `liquidacion_propuesta`.

En PostgreSQL la V8 ya existía (`V8__casos_alerta_demo`); en SQLite la carpeta salta de V7 a V9, lo que Flyway acepta.
