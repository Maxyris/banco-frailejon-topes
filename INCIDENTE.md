# Análisis del incidente del 15 de diciembre de 2026 — Topes v1

Fuente: el registro de la sección 4.1 del enunciado. «L07» significa la línea 07 del registro. Todas las horas son de Colombia.

## 1. Resumen

El 15 de diciembre, entre las 18:00 y las 18:58, `GET /api/v1/topes` respondió 504 a entre el 41 % y el 63 % de las peticiones. Durante ese tiempo el portal mostró a los clientes topes que no eran los vigentes: hubo 380 llamadas en 15 minutos y 2.341 quejas. Además, el 61 % de las sesiones del día tenía guardados en `localStorage` la cuenta y el celular completos.

| | Capa | Causa |
|---|---|---|
| **Causa raíz** | Servidor: servicio de topes, proceso `AplicadorCambiosJob` y su acceso a PostgreSQL | El job corre sin coordinación en las 3 réplicas, con concurrencia 256 y sobre el mismo pool de 10 conexiones que atiende la API. Cuando venció de golpe el pico de aumentos del día anterior, las réplicas se bloquearon entre sí en las mismas filas y dejaron sin conexiones a la API. |
| **Causa contribuyente** | Cliente: portal web 1.4.2 | Muestra como vigentes valores que no lo son: los de `localStorage` cuando la API falla y los valores solicitados después de un `201 PROGRAMADA`. Eso convirtió un problema de disponibilidad en un problema de integridad y confianza. Además, guarda datos completos del cliente en el navegador. |
| **Disparador** | Negocio | La notificación de la prima del 14 de diciembre a las 18:00 generó 186.214 solicitudes de aumento en 40 minutos (L28). Por la regla de 24 horas, todas vencieron el 15 de diciembre entre las 18:00 y las 18:40. |

El disparador no es la causa. El sistema debe soportar ese volumen: la campaña de junio puede igualarlo o superarlo.

## 2. Cronología

| Hora | Línea | Hecho | Lectura |
|---|---|---|---|
| 14 dic 18:00 | 4.1 | Notificación de la prima a 1,2 millones de clientes | |
| 14 dic 18:00–18:40 | L28 | 186.214 solicitudes de aumento | Unas 4.655 por minuto. Todas rigen 24 h después. |
| 15 dic 17:55:01 | L01–L02 | El job aplica 212 solicitudes en 1,9 s en una sola réplica | Línea base sana: volumen normal y una sola ejecución efectiva. |
| 18:00:01 | L03–L05 | Las 3 réplicas arrancan el job con **las mismas 4.318 solicitudes** | Sin coordinación: las 3 hacen el mismo trabajo. |
| 18:00:07 | L06 | PostgreSQL: `UPDATE topes_vigentes` espera un ShareLock > 1 s | Las réplicas compiten por las mismas filas. |
| 18:00:22 | L07 | topes-api-2: pool 10/10 y 1.874 adquisiciones en espera | `flatMap` con concurrencia 256 contra 10 conexiones. |
| 18:00:41 | L08 | api-1 termina: 1.540 aplicadas y 2.778 omitidas por conflicto de versión, en 40 s | El 64 % del trabajo fue duplicado y descartado; tardó 21 veces más que a las 17:55. |
| 18:01:00 | L09 | PostgreSQL: CPU 34 %, 30 de 200 conexiones, consulta media de 4 ms sin contar bloqueos | La base de datos no está saturada: el tiempo se va en esperas por bloqueo. |
| 18:05:01 | L10–L11 | api-1 y api-3 arrancan con 29.406 solicitudes | El rezago crece. api-2 sigue con su ejecución anterior y las ejecuciones se solapan. |
| 18:05:04 | L12–L13 | La API no obtiene conexión en 3.000 ms y el gateway responde 504 al 41 % de las peticiones | El job deja sin conexiones a la API porque comparten pool. |
| 18:05:09 | L14 | El cliente web 1.4.2 recibe el 504 y muestra como vigentes los topes de `localStorage` | Aparece el problema en el cliente. |
| 18:05:37 | L15 | Transferencias rechaza 6.000.000 por TOPE_EXCEDIDO con tope diario 3.000.000 leído de `topes_vigentes` | Transferencias aplica lo que dice la base de datos, que sigue sin el aumento porque el job va atrasado. |
| 18:06:00 | L16 | Transferencias: p95 de 120 ms y 0,2 % de errores, todos de negocio | El servicio de transferencias está sano. |
| 18:06:12 | L17 | El cliente web, tras un `201 PROGRAMADA`, guarda en `localStorage["topes"]` los valores enviados (15.000.000 / 5.000.000) | El cliente presenta lo solicitado como vigente. |
| 18:09:30 | L18 | Nodos: CPU 41 %, memoria 52 %, sin reinicios | La infraestructura está sana. |
| 18:12:48 | L19 | api-1: 9.880 aplicadas y 19.526 omitidas, en 7 min 47 s | Dos de cada tres operaciones se desperdician. |
| 18:15:00 | L20 | 380 llamadas: «el portal dice que mi tope es 15 millones y me rechaza la transferencia» | Impacto visible para el cliente. |
| 18:20:01 | L21 | api-2 arranca con 98.117 solicitudes | Rezago acumulado. |
| 18:25:10 | L22 | Operaciones amplía el pool de 10 a 30 por réplica y el timeout del gateway de 3 s a 10 s, con reinicio progresivo | Contención que empeora el problema (ver H4 y H5). |
| 18:31:40 | L23 | 214 procesos esperando bloqueo en `topes_vigentes` y un deadlock | Más conexiones significan más UPDATE concurrentes sobre las mismas filas. |
| 18:31:41 | L24 | 504 a los 10.002 ms en el 63 % de las peticiones | Peor que antes del cambio (41 %). |
| 18:44:05 | L25 | api-2: 98.117 «aplicadas o ya aplicadas», en 23 min 54 s | El último cambio vencido se aplica unos 44 min tarde. |
| 18:58:30 | L26 | 504 en el 0,4 % de las peticiones y p95 de 180 ms | Se recupera solo cuando el job se queda sin trabajo. |
| 19:05–19:30 | L27, L29, L30 | La prueba de carga del proveedor usó 5.000 solicitudes en 1 hora; hay 2.341 quejas; el 61 % de las sesiones tiene cuenta y celular completos en `localStorage` | |

## 3. Hipótesis descartadas

| # | Hipótesis | Se descarta por | Línea |
|---|---|---|---|
| H1 | La base de datos se quedó corta de capacidad | CPU al 34 %, 30 de 200 conexiones activas y consulta media de 4 ms sin contar esperas. El tiempo se pierde esperando bloqueos, no procesando. | L09, con L06 y L23 |
| H2 | Faltaron recursos en los nodos o los pods se reiniciaron | CPU al 41 %, memoria al 52 % y sin reinicios | L18 |
| H3 | El servicio de transferencias falló o leyó mal | p95 de 120 ms y 0,2 % de errores, todos de negocio. Rechazó con el tope que había en `topes_vigentes`, que es su contrato. | L15, L16 |
| H4 | El pool de conexiones era pequeño y bastaba con ampliarlo | Al pasar de 10 a 30 conexiones por réplica, los procesos en espera subieron a 214, apareció un deadlock y los 504 pasaron del 41 % al 63 %. El cuello de botella son los bloqueos de fila: más conexiones significan más contención. | L22, L23, L24 frente a L13 |
| H5 | El timeout del gateway (3 s) era demasiado corto | Con 10 s las peticiones siguieron fallando, ahora a los 10.002 ms, y en mayor proporción | L24 |
| H6 | La notificación generó un pico de consultas de los clientes | El incidente ocurre 24 h después de la notificación, justo cuando vencen los aumentos, y los 504 vienen del pool, no de un exceso de GET | L28, L03–L05, L12 |
| H7 | Los «conflictos de versión» indican datos corruptos | Las 3 réplicas leyeron las mismas 4.318 solicitudes: el control optimista descartó trabajo duplicado. Las 98.117 terminaron «aplicadas o ya aplicadas». | L03–L05, L08, L25 |
| H8 | La versión 1 ya estaba probada bajo carga | La prueba del proveedor usó 5.000 solicitudes en 1 hora (unas 83 por minuto). El pico real fue de 186.214 en 40 minutos (unas 4.655 por minuto), 56 veces más rápido. Tampoco reprodujo el vencimiento simultáneo 24 h después ni las 3 réplicas. | L27 frente a L28 |
| H9 | El cliente mostraba 15 millones porque la API devolvía datos erróneos | La API respondía 504 (L13) y el cliente mostraba lo de `localStorage` (L14), que había escrito con los valores enviados, no con los confirmados (L17) | L14, L17 |

## 4. Causa raíz y capa

**Servidor: servicio de topes, `AplicadorCambiosJob` y su acceso a PostgreSQL.** Cuatro defectos de diseño se combinan.

1. **Ejecución sin coordinación.** Cada réplica corre el job cada 5 minutos y lee el mismo conjunto de solicitudes (L03–L05). No hay elección de líder, ni bloqueo distribuido, ni `FOR UPDATE SKIP LOCKED`. El trabajo se triplica y las réplicas compiten por las mismas filas (L06, L08, L19).
2. **Concurrencia sin límite real.** `flatMap` con la concurrencia por defecto (256) lanza cientos de UPDATE contra un pool de 10 conexiones (L07). No hay orden de bloqueo entre réplicas, y de ahí el deadlock (L23).
3. **Pool compartido entre el job y la API.** No hay aislamiento: el trabajo por lotes deja sin conexiones a las lecturas de los clientes (L12, L13).
4. **Lo vigente depende de que un job llegue a tiempo.** `topes_vigentes` es una tabla que el job materializa. Si el job se atrasa, transferencias y portal usan topes que ya debieron cambiar (L15, L25: hasta unos 44 minutos tarde). La regla de 24 horas mueve el pico de solicitudes exactamente un día después (L28) y lo concentra en un job periódico.

**Cliente web 1.4.2 (causa contribuyente).** Este defecto no tumbó el servicio, pero es el origen directo de las quejas «el portal dice 15 millones»:

- muestra como vigentes los datos de `localStorage` cuando la API falla (L14);
- guarda como vigentes los valores enviados tras un `201 PROGRAMADA` (L17), aunque el aumento solo rige 24 h después;
- guarda la cuenta y el celular completos en el navegador (L30). Esto es un incidente de protección de datos en sí mismo, que se suma al de disponibilidad.

## 5. Contención (en el momento)

| Capa | Acción | Por qué |
|---|---|---|
| Servidor | Apagar `AplicadorCambiosJob` en 2 de las 3 réplicas, por propiedad o variable de entorno, y bajar su concurrencia a un valor menor que el pool (por ejemplo 4) | Elimina el trabajo duplicado y la contención (L03–L05, L08) |
| Servidor | Revertir el pool a 10 y el timeout del gateway a 3 s | Ampliarlos empeoró el problema (L22–L24) |
| Servidor | Si se necesita desbloquear ya: terminar los procesos en espera de bloqueo (`pg_terminate_backend`) y dejar una sola réplica aplicando | Libera las conexiones de la API |
| Cliente | Publicar de urgencia la versión 1.4.3: no leer ni escribir `localStorage["topes"]`, mostrar el error cuando la API falle y borrar la clave al cargar | Corta la fuente de las quejas y la exposición de datos (L14, L17, L30) |
| Negocio | Guion para el centro de contacto: el tope que rige es el que aplica transferencias, y un aumento rige 24 h después de solicitarlo | Responde a las 380 llamadas y 2.341 quejas (L20, L29) |
| Seguridad | Reportar la exposición de cuenta y celular completos (L30) al oficial de protección de datos | Datos personales en el navegador de 61 % de las sesiones |

## 6. Acciones permanentes

### Servidor

| # | Acción | Estado en este corte |
|---|---|---|
| S1 | **Calcular lo vigente al leer y eliminar el job.** El aumento rige cuando `rige_desde <= now()`; la vista `topes_vigentes` mantiene el contrato con transferencias. No hay pico diferido ni rezago. | Hecho: [schema.sql](api/src/main/resources/schema.sql) (vista) y `TopesServicio.vista` |
| S2 | Si alguna vez se necesita materializar: un solo ejecutor (ShedLock o advisory lock de PostgreSQL), lotes con `FOR UPDATE SKIP LOCKED LIMIT n` ordenados por `cliente_id`, concurrencia acotada y UPDATE idempotente con `WHERE estado = 'PROGRAMADA'` | No aplica (sin job) |
| S3 | Serializar las escrituras por cliente con un bloqueo de fila corto y un índice único parcial: «máximo un cambio programado» | Hecho: `TopesRepositorio.buscarEstadoParaActualizar` y `ux_solicitud_una_programada`. Lo cubre la prueba de concurrencia. |
| S4 | Aislar el trabajo por lotes de la API (pool separado) y usar un tiempo de adquisición menor que el timeout del gateway | `max-acquire-time: 2s` < 3 s. No hay pool de lotes porque no hay lotes. |
| S5 | `lock_timeout` y `statement_timeout` en la base de datos, para que una espera de bloqueo falle rápido en lugar de acumular | Pendiente (ver [RIESGOS.md](RIESGOS.md) R-08) |
| S6 | Métricas y alertas: tiempo de adquisición del pool, esperas por bloqueo, latencia de GET y, si hubiera job, antigüedad del cambio vencido más viejo sin aplicar | Pendiente |

### Cliente

| # | Acción | Estado en este corte |
|---|---|---|
| C1 | No guardar datos del cliente en el almacenamiento del navegador | Hecho. Lo verifican pruebas unitarias y e2e (`localStorage.length === 0`). |
| C2 | Si la API falla, mostrar el error y un botón para reintentar, nunca datos anteriores presentados como vigentes | Hecho: estado `error` de `MisTopes` |
| C3 | Mostrar lo solicitado como **cambio programado con su fecha**, separado de lo vigente, y recargar desde la API después de enviar | Hecho |
| C4 | La cuenta y el celular llegan enmascarados desde el servidor: el cliente no puede filtrar lo que nunca recibe | Hecho |
| C5 | Borrar `localStorage["topes"]` en la primera carga de la nueva versión, para limpiar sesiones existentes | Pendiente para el portal real: este corte no tiene sesiones heredadas |

### Proceso

- Pruebas de carga que reproduzcan la forma real del tráfico: el pico de solicitudes, su vencimiento simultáneo 24 h después y el número real de réplicas.
- Runbook: ante esperas por bloqueo, **no** ampliar el pool. Reducir la concurrencia de escritura.
- Coordinar con Mercadeo el envío de la notificación de junio por tandas (por ejemplo, por segmento a lo largo de varias horas). Con S1 no es indispensable, pero reduce el riesgo.

## 7. Cómo verificar antes de junio que no se repite

| Verificación | Cómo | Criterio de éxito |
|---|---|---|
| Pico diferido | En un ambiente de preproducción con 3 réplicas, cargar 250.000 solicitudes `PROGRAMADA` (un 35 % más que diciembre) con `rige_desde` repartido entre T y T+40 min, y medir GET a 50, 200 y 500 usuarios durante la ventana | p95 de GET ≤ 150 ms, 0 % de 504 y la vista `topes_vigentes` correcta en el segundo siguiente a cada `rige_desde` |
| Pico de solicitudes | Reproducir 4.700 POST por minuto durante 40 min, más un 20 %, junto con el tráfico de GET | 0 errores 5xx y sin esperas por bloqueo > 100 ms en `pg_stat_activity` |
| Concurrencia | Prueba automática con solicitudes simultáneas del mismo cliente | Un solo `PROGRAMADA` por cliente. Ya existe: `SolicitarCambioTest.concurrencia`. |
| Cliente ante fallos | Pruebas e2e con la API respondiendo 504 | Se muestra el error y nunca datos anteriores; el almacenamiento queda vacío. Ya existe: `e2e/mis-topes.spec.ts`. |
| Datos sensibles | Revisar el HTML, las respuestas y los registros buscando patrones de cuenta (`\d{4}-\d{4}-\d{4}`) y celular (`3\d{9}`) | Ninguna coincidencia. Ya existe una parte: `ConsultarTopesTest.sinDatosCompletos`. |
| Transferencias | Prueba de contrato con el equipo de transferencias sobre la vista `topes_vigentes` | Mismas columnas y valores que la tabla anterior |
| Ensayo general | Enviar la notificación de junio primero a un 5 % de la base y observar métricas 24 h después | Sin alertas antes de ampliar al 100 % |
