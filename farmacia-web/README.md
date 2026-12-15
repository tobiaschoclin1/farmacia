# 🌐 Farmacia Web

Versión web del sistema de gestión de farmacia, construida con Spring Boot.

## 🚀 Deployment: Azure App Service

Desplegado en Azure App Service (Linux, plan Free, región brazilsouth).

### Requisitos previos

1. Cuenta de Azure con App Service
2. PostgreSQL gratuito (recomendado Neon): https://neon.tech/
3. Repositorio en GitHub

### Variables de entorno

- `DATABASE_URL`
- `DATABASE_USER`
- `DATABASE_PASSWORD`
- `JAVA_OPTS=-Xmx512m -Xms256m`

## 🛠️ Desarrollo local

```bash
# Desde el directorio raíz del proyecto
mvn clean install

# Ejecutar
cd farmacia-web
mvn spring-boot:run

# Abrir en el navegador
open http://localhost:8080
```

## 📊 Endpoints API

- `GET /` - Dashboard principal
- `GET /productos` - Lista de productos
- `GET /api/dashboard/kpis` - KPIs del dashboard
- `GET /api/dashboard/proximos-vencer` - Productos próximos a vencer
- `GET /api/dashboard/stock-bajo` - Productos con stock bajo
- `GET /api/productos` - Lista completa de productos
- `POST /api/productos` - Crear producto
- `PUT /api/productos/{id}` - Actualizar producto
- `DELETE /api/productos/{id}` - Eliminar producto

## 🎨 Diseño

El diseño web replica exactamente la versión desktop de JavaFX:
- Misma paleta de colores
- Mismos componentes visuales
- Misma estructura de navegación
- Mismo estilo profesional tipo SaaS
