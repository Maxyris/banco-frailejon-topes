# Banco Frailejón — Autogestión de topes

Corte vertical del portal para que un cliente consulte sus topes de transferencia y solicite cambios.

| Carpeta | Qué hay |
|---|---|
| `api/` | Servicio Java 17 + Spring Boot 3.4 + WebFlux + R2DBC sobre PostgreSQL 16 |
| `web/` | Cliente Angular 21 (standalone, signals) con la pantalla **Mis topes** |
| `perf/` | Medición de rendimiento de `GET /api/v1/topes` (autocannon, 50 conexiones) |
| `docker-compose.yml` | Base de datos PostgreSQL para ejecución local |

Documentos: [DECISIONES.md](DECISIONES.md) · [INCIDENTE.md](INCIDENTE.md) · [RIESGOS.md](RIESGOS.md) · [GUIA-EXTENSION.md](GUIA-EXTENSION.md) · [CHANGELOG.md](CHANGELOG.md)

## Requisitos

- JDK 17 o superior (el proyecto compila con `release 17`).
- Docker Desktop en ejecución: la base de datos local y las pruebas de integración (Testcontainers) lo usan.
- Node.js 20 o superior y npm 11 (`npx npm@11`): npm 10.9 falla al resolver las dependencias opcionales de Vitest.

Maven no hace falta instalarlo: se usa el Maven Wrapper (`mvnw`).

## Ejecutar

```powershell
docker compose up -d --wait
```

```powershell
cd api; .\mvnw.cmd spring-boot:run
```

Con la API corriendo, en otra terminal:

```powershell
cd web; npx npm@11 ci; npm start
```

La pantalla queda en `http://localhost:4200`. El proxy de desarrollo (`web/proxy.conf.json`) reenvía `/api` a la API y agrega `X-Cliente-Id: c-2b8e40`, como lo haría la puerta de enlace. El cliente nunca envía ni conoce la identidad.

La API queda en `http://localhost:8080`. Al iniciar, carga los límites de segmento y los 5 clientes de prueba del enunciado; cada arranque borra y recarga esos datos.

La puerta de enlace no forma parte del corte: el cliente se identifica con la cabecera `X-Cliente-Id`.

```powershell
curl.exe -s http://localhost:8080/api/v1/topes -H "X-Cliente-Id: c-2b8e40"
```

```powershell
curl.exe -s -X POST http://localhost:8080/api/v1/topes/solicitudes -H "X-Cliente-Id: c-7f3a91" -H "Content-Type: application/json" -d '{\"topeDiario\":2000000,\"topePorTransferencia\":800000}'
```

## Probar

Un solo comando ejecuta las pruebas unitarias y de integración de la API. Testcontainers levanta su propio PostgreSQL, así que no necesita `docker compose`, solo Docker en ejecución.

```powershell
cd api; .\mvnw.cmd test
```

| Prueba | Qué cubre |
|---|---|
| `ValidadorTopesTest` | Cada regla 422 por separado, su prioridad y la clasificación aumento/reducción |
| `ConsultarTopesTest` | GET: enmascarado, topes que rigen según el reloj, aumento vencido, límites leídos de la BD, vista `topes_vigentes`, 404 |
| `SolicitarCambioTest` | POST: APLICADA/PROGRAMADA, caso mixto, reemplazo del programado, consolidación del vencido, concurrencia, cada código 400/404/422 |

Pruebas del cliente (Vitest: reglas, estados, errores del servidor y almacenamiento):

```powershell
cd web; npm test
```

### Accesibilidad (WCAG 2.2 AA)

Playwright con axe-core revisa la pantalla cargada, los errores visibles, el error de API y el resultado. También comprueba que a 360 px no haya desplazamiento horizontal, que se pueda operar con teclado y que el almacenamiento del navegador quede vacío. La API se simula con `page.route`, así que no hace falta tenerla corriendo.

```powershell
cd web; npx playwright install chromium; npm run e2e
```

```powershell
cd web; npm run e2e:firefox
```

`npm run e2e` corre Chrome y Edge, este último con el Edge instalado. `e2e:firefox` corre Firefox dentro de la imagen oficial de Playwright en Docker, porque Smart App Control de Windows bloquea el `firefox.exe` sin firma que descarga Playwright. En Linux o macOS, `npm run e2e:todos` corre los tres navegadores localmente.

Resultado actual: 7/7 en Chrome, 7/7 en Edge, 7/7 en Firefox, sin violaciones de axe.

### Rendimiento

Con la API corriendo:

```powershell
cd perf; npm install; node get-topes.mjs
```

Lanza 50 conexiones concurrentes durante 20 s contra `GET /api/v1/topes`, rotando entre los 5 clientes. Falla si la latencia p97,5 supera 150 ms. autocannon no reporta p95, así que p97,5 es una cota más estricta. El resultado queda en `perf/results/get-topes.json`.

Última medición en el equipo de desarrollo: **p50 11 ms · p90 25 ms · p97,5 41 ms · p99 71 ms**, con 3.215 req/s, 0 errores y 0 respuestas no-2xx.

## Contrato

| Método | Ruta | Respuestas |
|---|---|---|
| GET | `/api/v1/topes` | 200, 404 `CLIENTE_NO_ENCONTRADO` |
| POST | `/api/v1/topes/solicitudes` | 201 `APLICADA` o `PROGRAMADA`; 400 `VALIDACION`; 404 `CLIENTE_NO_ENCONTRADO`; 422 `FUERA_DE_LIMITES`, `MULTIPLO_INVALIDO`, `TRANSFERENCIA_SUPERA_DIARIO`, `SIN_CAMBIOS` |

Reglas:

- **Aumento:** sube al menos un tope. Toda la solicitud queda `PROGRAMADA` y rige 24 h después.
- **Reducción:** queda `APLICADA` y rige de inmediato.
- Una solicitud nueva cancela el cambio programado pendiente.

Las fechas se guardan en UTC y se devuelven en hora de Colombia (`-05:00`).

## Versionamiento

[Versionamiento semántico](https://semver.org/lang/es/) con etiquetas `vX.Y.Z` en `main`, commits con [Conventional Commits](https://www.conventionalcommits.org/es/) y una rama por parte, fusionada en `main` mediante PR. Los cambios de cada versión están en [CHANGELOG.md](CHANGELOG.md).
