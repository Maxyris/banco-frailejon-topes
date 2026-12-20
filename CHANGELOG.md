# Changelog

Formato basado en [Keep a Changelog](https://keepachangelog.com/es-ES/1.1.0/) y [versionamiento semántico](https://semver.org/lang/es/).

## [0.1.0] — 2026-12-20

### Agregado
- API `GET /api/v1/topes` y `POST /api/v1/topes/solicitudes` con Spring Boot 3, WebFlux y R2DBC sobre PostgreSQL.
- Entidades `ConfiguracionTopes` y `SolicitudCambioTope`, límites por segmento en base de datos y carga de los datos de prueba al iniciar.
- Reglas de negocio: aumento programado a 24 h, reducción inmediata, caso mixto como aumento y un solo cambio programado por cliente.
- Vista `topes_vigentes` para el servicio de transferencias, calculada al leer y sin job de aplicación.
- Pruebas unitarias y de integración con Testcontainers, y medición de rendimiento con autocannon.
