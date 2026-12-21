# Changelog

Formato basado en [Keep a Changelog](https://keepachangelog.com/es-ES/1.1.0/) y [versionamiento semántico](https://semver.org/lang/es/).

## [1.0.0] — 2026-12-20

Entrega completa de la prueba técnica.

### Agregado
- `INCIDENTE.md`: cronología, hipótesis descartadas con evidencia, causa raíz (job del servidor) y causa contribuyente (cliente 1.4.2), contención, acciones permanentes y verificación antes de junio.
- `RIESGOS.md`: 14 riesgos del corte con probabilidad, impacto, mitigación y verificación.
- `GUIA-EXTENSION.md`: cómo agregar el tope de transferencias a otros bancos.
- `DECISIONES.md`: supuestos, 33 decisiones con alternativas y lo que se probó y lo que no.

### Corregido
- La carga de datos de prueba (que borra y recarga las tablas) solo se enciende con el perfil `local`.

## [0.2.0] — 2026-12-20

### Agregado
- Pantalla **Mis topes** en Angular 21: cuenta y celular enmascarados, topes vigentes, cambio programado, límites del segmento y formulario **Cambiar topes**.
- Validación en el cliente con las mismas reglas, el mismo orden y los mismos códigos que el servidor, usando los límites que entrega la API.
- Errores del servidor junto a cada campo, estados de carga, error y envío, y resultado aplicado o programado con su fecha.
- Pruebas con Vitest y revisión de accesibilidad WCAG 2.2 AA con Playwright y axe en Chrome, Edge y Firefox.

### Corregido
- El clic de enviar ya no se pierde cuando aparece un error al salir del último campo.
- El foco llega al primer error en Firefox y al aviso de resultado después de enviar.

### Seguridad
- Ningún dato del cliente se guarda en el almacenamiento del navegador. Si la API falla, no se muestran datos anteriores como vigentes.

## [0.1.0] — 2026-12-20

### Agregado
- API `GET /api/v1/topes` y `POST /api/v1/topes/solicitudes` con Spring Boot 3, WebFlux y R2DBC sobre PostgreSQL.
- Entidades `ConfiguracionTopes` y `SolicitudCambioTope`, límites por segmento en base de datos y carga de los datos de prueba al iniciar.
- Reglas de negocio: aumento programado a 24 h, reducción inmediata, caso mixto como aumento y un solo cambio programado por cliente.
- Vista `topes_vigentes` para el servicio de transferencias, calculada al leer y sin job de aplicación.
- Pruebas unitarias y de integración con Testcontainers, y medición de rendimiento con autocannon.
