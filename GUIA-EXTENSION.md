# Guía: agregar el tope de transferencias a otros bancos

Esta guía es para quien extiende el corte por primera vez. Al terminarla, el cliente podrá consultar y cambiar un **tercer tope**: la suma máxima diaria de sus transferencias a otros bancos. El cambio toca persistencia, dominio, API, pantalla y pruebas, en ese orden.

Antes de empezar, ejecuta las pruebas y confirma que todo está en verde. Así sabrás que cualquier fallo posterior es tuyo:

```powershell
cd api; .\mvnw.cmd test
```

```powershell
cd web; npm test
```

## 0. Confirma las reglas con el negocio (antes de escribir código)

Escribe las respuestas en DECISIONES.md. Esta guía asume las siguientes; si Riesgo decide otra cosa, cambia solo la regla correspondiente.

| Pregunta | Supuesto de esta guía |
|---|---|
| Nombre en el contrato | `topeOtrosBancos` (JSON), `tope_otros_bancos` (BD) |
| Qué limita | La suma diaria de transferencias a otros bancos |
| Límites | El mismo mínimo y múltiplo del segmento, y un máximo nuevo por segmento: `maximoOtrosBancos` |
| Regla cruzada | `topeOtrosBancos` ≤ `topeDiario` → si no se cumple, 422 con el nuevo código `OTROS_BANCOS_SUPERA_DIARIO` |
| ¿Cuenta para «aumento»? | Sí: si sube cualquiera de los **tres** topes, toda la solicitud es un aumento y rige en 24 h |
| ¿Es obligatorio en el POST? | Sí. El portal y la API se publican juntos. Si otros clientes ya consumen la API, es un cambio incompatible: versión MAYOR o un periodo en que el campo sea opcional (ver la sección 7). |

## 1. Persistencia — `api/src/main/resources/schema.sql`

1. Agrega `maximo_otros_bancos BIGINT NOT NULL` a `limites_segmento`.
2. Agrega `tope_otros_bancos BIGINT NOT NULL CHECK (tope_otros_bancos > 0)` a `configuracion_topes` y a `solicitud_cambio_tope`.
3. Actualiza la vista `topes_vigentes` con la nueva columna, usando el mismo `CASE WHEN s.rige_desde <= now() ...` que las otras dos. **Si olvidas la vista, transferencias nunca verá el tope nuevo.**

`schema.sql` usa `CREATE TABLE IF NOT EXISTS`, así que **no altera tablas que ya existen**. En local basta con recrear la base:

```powershell
docker compose down -v; docker compose up -d --wait
```

En un ambiente con datos reales hace falta una migración (`ALTER TABLE ... ADD COLUMN ... NOT NULL DEFAULT <valor acordado>`). Es el momento de adoptar Flyway; ver «Si tuviera más tiempo» en DECISIONES.md.

4. Carga los nuevos valores en `config/DatosIniciales.java`: el máximo de cada segmento en `limite(...)` y el tope de cada cliente en `cliente(...)` y `programada(...)`.

## 2. Dominio — `api/src/main/java/co/frailejon/topes/dominio/`

| Archivo | Cambio |
|---|---|
| `Topes.java` | Agrega el componente `otrosBancos` al record e inclúyelo en `esAumentoRespectoDe` |
| `Limites.java` | Agrega `maximoOtrosBancos` |
| `ErrorCampo.java` | Agrega la constante `TOPE_OTROS_BANCOS = "topeOtrosBancos"` |
| `ErrorNegocio.java` | Agrega la constante `OTROS_BANCOS_SUPERA_DIARIO` |
| `ValidadorTopes.java` | Valida el tercer campo con `errorDeCampo(TOPE_OTROS_BANCOS, ..., limites.maximoOtrosBancos(), ...)` y agrega la regla cruzada **en el mismo orden** que las otras: después de los errores por campo y antes de `SIN_CAMBIOS` |

Al cambiar el record `Topes`, el compilador marca cada lugar que construye un `Topes`. Úsalo como lista de tareas: `.\mvnw.cmd -q compile`.

## 3. Persistencia (código) — `persistencia/`

| Archivo | Cambio |
|---|---|
| `ConfiguracionTopes.java`, `SolicitudCambioTope.java` | Agrega el campo y pásalo en `topes()` |
| `TopesRepositorio.java` | `SELECT_ESTADO`: agrega `c.tope_otros_bancos`, `l.maximo_otros_bancos` y `s.tope_otros_bancos AS s_tope_otros_bancos`. `aEstado`: léelos. `actualizarTopes` e `insertarSolicitud`: escríbelos. |

Error común: leer con `fila.get("columna", Long.class)` una columna que no está en el `SELECT` devuelve un error o `null`, y el *unboxing* a `long` lanza `NullPointerException`. Si una prueba falla con NPE en `aEstado`, revisa el `SELECT`.

## 4. Servicio — `servicio/TopesServicio.java`

Casi no cambia porque trabaja con `Topes`. Revisa las dos llamadas a `actualizarTopes` (al consolidar el vencido y al aplicar una reducción) y la construcción de `SolicitudCambioTope` en `registrar`.

## 5. API — `web/`

| Archivo | Cambio |
|---|---|
| `Dtos.java` | Agrega `topeOtrosBancos` a `TopesDto`, `CambioProgramadoDto` y `SolicitudRespuesta`, y `maximoOtrosBancos` a `LimitesDto` |
| `LectorSolicitud.java` | Lee el tercer campo con `entero(cuerpo, TOPE_OTROS_BANCOS, errores)`. Así hereda los códigos 400 `REQUERIDO` y `ENTERO_POSITIVO`. |

**No** cambies `LectorSolicitud` por un DTO enlazado por Jackson: aceptaría `"2000000"` o `1.5` y rompería el 400 del contrato. El motivo está en el Javadoc de la clase.

## 6. Pruebas del servidor (`api/src/test/...`)

Agrega al menos:

- `ValidadorTopesTest`: `FUERA_DE_LIMITES` y `MULTIPLO_INVALIDO` en `topeOtrosBancos`, `OTROS_BANCOS_SUPERA_DIARIO`, el valor igual al diario (válido), `SIN_CAMBIOS` con los tres iguales, y aumento si solo sube el tercero.
- `ConsultarTopesTest.consultaCompleta`: `jsonPath` de `vigentes.topeOtrosBancos`, `cambioProgramado.topeOtrosBancos` y `limites.maximoOtrosBancos`.
- `ConsultarTopesTest.vistaParaTransferencias`: la nueva columna de la vista.
- `SolicitarCambioTest`: 400 si falta el campo, 422 del código nuevo y un aumento que sube solo el tercer tope (`PROGRAMADA`).
- Actualiza el JSON de **todas** las peticiones existentes en `SolicitarCambioTest`. Si falta el campo, ahora responden 400.

```powershell
cd api; .\mvnw.cmd test
```

## 7. Cliente — `web/src/app/topes/`

| Archivo | Cambio |
|---|---|
| `topes.models.ts` | Agrega `'topeOtrosBancos'` al tipo `Campo`, `topeOtrosBancos` a `Topes` y `maximoOtrosBancos` a `Limites`. TypeScript marcará todo lo que falta. |
| `reglas-topes.ts` | `validarSolicitud` recibe el tercer texto. Agrega el campo a `ETIQUETAS`, aplica la regla cruzada en el mismo orden que el servidor, incluye el tercero en `esAumento` y agrega el mensaje de `OTROS_BANCOS_SUPERA_DIARIO` en `mensajeDeCampo`. Usa **siempre** el máximo que llega en `limites`, nunca un número fijo. |
| `cambiar-topes-form.ts` | Agrega `textoOtrosBancos` (`linkedSignal`), `errorOtrosBancos`, `ayudaOtrosBancos`, el `viewChild` del input y el tercer paso en `enfocarPrimerError`, en el orden visual de los campos |
| `cambiar-topes-form.html` | Copia un bloque `.campo` completo: `label` con `for`, ayuda con `id`, input con `aria-invalid` y `aria-describedby`, y el `<p id="error-otros-bancos">` **siempre presente** (reserva el espacio; ver el comentario en el HTML) |
| `mis-topes.html` | Muestra el tercer tope en «Topes vigentes» y «Cambio programado», y su máximo en «Límites de tu segmento» |

Pruebas del cliente:

- `reglas-topes.spec.ts`: los mismos casos que agregaste en `ValidadorTopesTest`, porque las dos tablas deben coincidir.
- `mis-topes.spec.ts`: agrega el campo a los datos de ejemplo (`PREFERENTE`), un caso de error del servidor en el tercer campo y el cuerpo esperado del POST.
- `e2e/mis-topes.spec.ts`: agrega el campo a `TOPES`. Las revisiones de axe y de 360 px cubrirán el campo nuevo sin cambios.

```powershell
cd web; npm test; npm run e2e
```

## 8. Documentación y versión

1. README: actualiza la tabla del contrato con el campo y el código nuevos.
2. CHANGELOG: crea una entrada nueva. Un campo nuevo **obligatorio** en el POST rompe a los clientes actuales, así que es versión MAYOR (`2.0.0`). Si primero se publica como opcional, es MENOR, y pasa a obligatorio en la siguiente MAYOR.
3. DECISIONES.md: registra las respuestas de la sección 0.
4. Commits pequeños con Conventional Commits, en este orden: `feat(api)` esquema y dominio → `feat(api)` contrato → `test(api)` → `feat(web)` → `test(web)` → `docs`. Una rama `feat/tope-otros-bancos` con su PR hacia `main`.

## Errores comunes

| Síntoma | Causa probable |
|---|---|
| Transferencias no aplica el tope nuevo aunque el portal lo muestra | No actualizaste la vista `topes_vigentes` |
| `NullPointerException` en `TopesRepositorio.aEstado` | Falta la columna en `SELECT_ESTADO` o el alias `s_...` no coincide |
| La aplicación arranca, pero las tablas no tienen la columna | `schema.sql` no altera tablas existentes: recrea la base en local y escribe una migración para los ambientes reales |
| El cliente acepta lo que el servidor rechaza, o al revés | El orden o el límite de la regla difiere entre `ValidadorTopes` y `reglas-topes.ts`, o el cliente usa un número fijo |
| Un aumento que solo sube el tercer tope queda `APLICADA` | Falta el tercer campo en `Topes.esAumentoRespectoDe` (servidor) o en `esAumento` (cliente) |
| El error del servidor aparece arriba y no junto al campo | El nombre del campo en `ErrorCampo` no coincide con el `Campo` del cliente (`topeOtrosBancos`) |
| axe reporta `label` o `aria-describedby` inválidos | Copiaste el bloque HTML sin cambiar los `id` |
| Las pruebas de `SolicitarCambioTest` responden 400 de repente | Los JSON de las pruebas existentes no incluyen el campo nuevo |
| Una cifra en pesos sale con decimales | Usa `pesos()` de `formato.ts`, no `toLocaleString` suelto |
