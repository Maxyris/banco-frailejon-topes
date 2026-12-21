# Registro de decisiones — DS-FS-20261218-sraf
Inicio: 18:25 · Fin de la Parte 1: 18:39 · Fin: 19:06 (20 de diciembre de 2026, hora de Colombia)

Las horas son reales y salen de la historia de commits (`git log --format="%ad %s" --date=format:%H:%M`). El inicio es la hora del primer commit, cuando arrancó el trabajo sobre el repositorio.

## Supuestos

| # | Supuesto | Por qué lo asumí | Qué cambiaría si es falso |
|---|---|---|---|
| S-01 | Si una solicitud sube **cualquiera** de los dos topes, toda la solicitud es un aumento y rige en 24 h, aunque el otro tope baje | El 64 % de los fraudes sube topes con una sesión robada. Retrasar todo es lo seguro, y el contrato devuelve un solo `estado` por solicitud. | Dividirla en dos solicitudes (reducción `APLICADA` y aumento `PROGRAMADA`) y cambiar la respuesta del POST |
| S-02 | Una solicitud nueva **reemplaza** el cambio programado pendiente (queda `CANCELADA`); si es un aumento, las 24 h cuentan desde la nueva | El glosario dice «un cliente tiene como máximo uno» y el contrato no tiene un código para rechazar | Responder 409 con un código nuevo, por ejemplo `CAMBIO_PROGRAMADO_EXISTENTE` |
| S-03 | Una reducción con un aumento pendiente rige ya y **cancela** el aumento | El cliente que baja sus topes no espera que 24 h después suban solos | Conservar el aumento pendiente |
| S-04 | `SIN_CAMBIOS` compara contra los topes **vigentes**, no contra el cambio programado | Así lo dice la tabla de errores del contrato | Comparar también contra el programado |
| S-05 | El mínimo (100.000) y el múltiplo (10.000) aplican a los dos topes; cada máximo aplica a su tope | Tabla de límites de 4.1 | Ajustar `ValidadorTopes` y `reglas-topes.ts` |
| S-06 | Un tope por transferencia **igual** al diario es válido | El error es «mayor que el tope diario» | Cambiar `>` por `>=` en ambas capas |
| S-07 | La solicitud de c-5e0a17 (10 de diciembre a las 08:00) ya rige: GET devuelve 4.000.000 / 1.500.000 como vigentes | Rige 24 h después, el 11 de diciembre, antes de cualquier arranque posible | Nada: se calcula con el reloj |
| S-08 | La solicitud de c-2b8e40 se registra 2 h antes del arranque y rige 22 h después de él | Literal del enunciado | — |
| S-09 | Formato enmascarado: `Ahorros ••••0935` y `••• ••• ••03` | Es el ejemplo de GET del contrato | Cambiar `Enmascarador` |
| S-10 | Ante errores de varios tipos, el código principal es el más grave (`FUERA_DE_LIMITES` > `MULTIPLO_INVALIDO`) y `campos` lista el error de cada campo | El contrato tiene un solo `codigo` pero una lista de `campos` | Cambiar la prioridad en `ValidadorTopes` |
| S-11 | Los 400 llevan en `campos` los códigos `REQUERIDO` o `ENTERO_POSITIVO` | El contrato define `VALIDACION` pero no los códigos por campo; sin ellos el formulario no puede ubicar el error | Ajustar los nombres de los códigos |
| S-12 | Un `X-Cliente-Id` con formato inválido se trata como desconocido (404), sin consultar la base de datos | El contrato dice «ausente o desconocido» y la puerta de enlace siempre envía un identificador válido | Responder 400 |
| S-13 | El segmento del cliente no cambia en este corte | No hay endpoint ni regla para eso | Validar contra el segmento vigente al regir |
| S-14 | Los «límites del segmento» los actualiza Riesgo directamente en la tabla `limites_segmento` (o con un proceso fuera de este corte) | El enunciado no pide pantalla ni endpoint para Riesgo | Agregar un endpoint de administración con su propio control de acceso |

## Decisiones

### D-01 Java 17 como objetivo con Spring Boot 3.4 y WebFlux
- **Tema:** stack
- **Contexto:** se exige Java 17+, Spring Boot 3 y WebFlux. El equipo tiene JDK 18 instalado, que no es LTS.
- **Alternativas consideradas:** (a) instalar JDK 21 LTS: lenguaje más nuevo, pero hay que descargar e instalar y no aporta nada a un servicio reactivo; (b) compilar con `release 17` usando el JDK 18: sin instalar nada y corre en cualquier JDK ≥ 17.
- **Decisión:** `java.version=17` en el pom y Spring Boot 3.4.1.
- **Por qué:** 17 es LTS y es el mínimo pedido; el evaluador lo ejecuta con cualquier JDK moderno.
- **Consecuencias y trade-offs:** no uso funciones posteriores a 17, como el *pattern matching* de `switch`. No es una deuda relevante.
- **Dónde se ve:** `api/pom.xml`.

### D-02 Maven con Maven Wrapper
- **Tema:** stack
- **Contexto:** el proyecto debe compilarse y probarse con un comando documentado.
- **Alternativas consideradas:** Gradle (no está instalado y su configuración es más extensa) o Maven con wrapper.
- **Decisión:** Maven con `mvnw`, que fija Maven 3.9.9.
- **Por qué:** Maven ya estaba instalado y el wrapper evita depender de la versión de cada equipo.
- **Consecuencias y trade-offs:** un pom algo más largo.
- **Dónde se ve:** `api/mvnw*`, `api/.mvn/`.

### D-03 PostgreSQL 16 en Docker
- **Tema:** datos
- **Contexto:** la persistencia relacional es libre, pero debe levantarse con un comando.
- **Alternativas consideradas:** (a) H2 en memoria: sin instalar nada, pero con otro dialecto y otro modelo de bloqueos, lo que vuelve las pruebas de concurrencia poco creíbles y difíciles de relacionar con el incidente; (b) PostgreSQL en Docker: el mismo motor de producción y de la versión 1; (c) PostgreSQL para ejecutar y H2 para las pruebas: dos dialectos que mantener.
- **Decisión:** PostgreSQL 16 con `docker compose up -d --wait`, y el mismo motor en las pruebas mediante Testcontainers.
- **Por qué:** el incidente es de bloqueos en PostgreSQL. Probar con otro motor no demostraría que el corte no los repite. La prueba de concurrencia encontró un defecto que H2 no habría mostrado (D-10).
- **Consecuencias y trade-offs:** hace falta Docker Desktop para ejecutar y probar.
- **Dónde se ve:** `docker-compose.yml`, `PruebaIntegracion.java`.

### D-04 SQL explícito con `DatabaseClient` en lugar de repositorios de Spring Data
- **Tema:** patrón
- **Contexto:** GET debe tener un p95 ≤ 150 ms y POST necesita bloqueo de fila.
- **Alternativas consideradas:** (a) `R2dbcRepository` con entidades anotadas: menos código, pero GET haría 3 consultas (configuración, límites y programada), `FOR UPDATE` necesitaría `@Query`, y un `@Id` asignado (UUID) provoca UPDATE en lugar de INSERT; (b) `DatabaseClient` con SQL: una consulta con JOIN para GET y control total del bloqueo.
- **Decisión:** `TopesRepositorio` con `DatabaseClient`. Las entidades `ConfiguracionTopes` y `SolicitudCambioTope` son records inmutables mapeados a mano.
- **Por qué:** una sola ida a la base de datos por GET (medido: p97,5 de 41 ms) y el bloqueo explícito que exige la concurrencia.
- **Consecuencias y trade-offs:** el mapeo es manual. Un error en un alias aparece en las pruebas de integración, no al compilar (documentado en GUIA-EXTENSION).
- **Dónde se ve:** `persistencia/TopesRepositorio.java`.

### D-05 Esquema con `schema.sql` y `spring.sql.init`, sin Flyway
- **Tema:** datos
- **Contexto:** el esquema debe crearse al arrancar.
- **Alternativas consideradas:** (a) Flyway o Liquibase: migraciones versionadas, pero Flyway necesita un driver JDBC adicional (bloqueante, aunque solo al arrancar) y es más configuración para un corte nuevo; (b) `schema.sql` idempotente (`IF NOT EXISTS`).
- **Decisión:** `schema.sql`.
- **Por qué:** no hay esquema previo que migrar y cabe en el tiempo de la prueba.
- **Consecuencias y trade-offs:** no altera tablas existentes. El primer cambio de esquema en un ambiente real necesitará Flyway (está en GUIA-EXTENSION y en «Si tuviera más tiempo»).
- **Dónde se ve:** `api/src/main/resources/schema.sql`.

### D-06 Límites de segmento en la base de datos, entregados por GET
- **Tema:** arquitectura
- **Contexto:** Riesgo ajusta los límites varias veces al año y cada ajuste debe regir el mismo día sin publicar el cliente.
- **Alternativas consideradas:** (a) constantes en el código: obligan a desplegar; (b) `application.yml`: obliga a reiniciar o desplegar configuración; (c) una tabla `limites_segmento`, leída en cada petición y enviada al cliente en `limites`.
- **Decisión:** la tabla, sin caché.
- **Por qué:** un `UPDATE` rige en la siguiente petición, tanto para validar en el servidor como para el formulario. Lo prueba `ConsultarTopesTest.limitesDesdeBaseDeDatos`.
- **Consecuencias y trade-offs:** un JOIN más por GET, de costo despreciable (3 filas). Sin caché no hay que invalidar nada.
- **Dónde se ve:** `schema.sql`, `Dtos.LimitesDto`, `reglas-topes.ts`.

### D-07 Lo vigente se calcula al leer: sin job y con la vista `topes_vigentes`
- **Tema:** arquitectura
- **Contexto:** «GET devuelve los topes que rigen al momento de la consulta». La versión 1 cayó porque un job en 3 réplicas aplicaba los aumentos vencidos (INCIDENTE.md).
- **Alternativas consideradas:** (a) un job como el de la versión 1: es lo que falló; (b) un job con un solo ejecutor y `FOR UPDATE SKIP LOCKED` por lotes: corrige la contención, pero sigue habiendo rezago y un pico diario; (c) calcular al leer: `rige_desde <= ahora` decide si el programado ya rige, y la siguiente escritura del cliente lo consolida.
- **Decisión:** (c), más la vista `topes_vigentes` para que transferencias lea lo mismo con `now()`.
- **Por qué:** elimina por diseño el pico diferido, el rezago y la contención. Un aumento rige en el segundo exacto, sin depender de que un proceso llegue a tiempo.
- **Consecuencias y trade-offs:** la tabla `configuracion_topes` puede tener un valor «viejo» hasta la siguiente escritura, así que nadie debe leerla directamente: la vista es el contrato (RIESGOS R-03). GET usa el reloj de la aplicación y la vista usa el de PostgreSQL (RIESGOS R-05).
- **Dónde se ve:** `TopesServicio.vista`, `TopesServicio.registrar`, vista en `schema.sql`.

### D-08 Una solicitud mixta es un aumento (supuesto S-01)
- **Tema:** diseño
- **Contexto:** el glosario no dice qué pasa si un tope sube y el otro baja.
- **Alternativas consideradas:** dividir la solicitud, que es más fiel al glosario, pero devolvería dos estados en una sola respuesta; o tratarla toda como aumento.
- **Decisión:** toda la solicitud queda `PROGRAMADA` a 24 h.
- **Por qué:** es la opción segura frente al fraude con sesión robada y mantiene un estado por solicitud.
- **Consecuencias y trade-offs:** la parte que baja también espera 24 h. El cliente que quiera bajar ya debe enviar solo reducciones.
- **Dónde se ve:** `Topes.esAumentoRespectoDe`, `esAumento` en `reglas-topes.ts`, prueba `mixtaEsAumento`.

### D-09 Una solicitud nueva cancela el programado pendiente (supuestos S-02 y S-03)
- **Tema:** diseño
- **Contexto:** como máximo un cambio programado por cliente.
- **Alternativas consideradas:** rechazar con 409 (un código fuera del contrato y peor experiencia) o reemplazar.
- **Decisión:** reemplazar y dejar el anterior `CANCELADA`, para conservar la historia.
- **Por qué:** cumple «máximo uno» sin códigos nuevos y deja la auditoría en la tabla.
- **Consecuencias y trade-offs:** reiniciar el plazo de 24 h puede usarse como abuso (RIESGOS R-12).
- **Dónde se ve:** `TopesServicio.registrar`, pruebas `nuevoAumentoReemplaza` y `reduccionCancelaAumento`.

### D-10 Concurrencia: bloqueo de la fila del cliente e índice único parcial
- **Tema:** datos
- **Contexto:** dos POST simultáneos del mismo cliente podrían dejar dos programados o aplicar sobre un estado viejo.
- **Alternativas consideradas:** (a) versión optimista: obliga al cliente a reintentar y es justo lo que desperdició el 64 % del trabajo en la versión 1; (b) advisory lock de PostgreSQL: correcto, pero más opaco; (c) `SELECT ... FOR UPDATE` sobre la fila del cliente: serializa solo a ese cliente.
- **Decisión:** (c) en **dos sentencias**: primero bloquear y después leer. Como última defensa, el índice único parcial `ux_solicitud_una_programada`.
- **Por qué:** la prueba de concurrencia demostró que un `SELECT ... JOIN ... FOR UPDATE OF c` en una sola sentencia devolvía, después de esperar el bloqueo, la solicitud programada de la foto anterior (en READ COMMITTED se revalida solo la fila bloqueada). El índice rechazó el duplicado (5 de 8 respuestas fueron 409). Con dos sentencias, la lectura usa una foto nueva y las 8 solicitudes concurrentes dan 201, con 1 programada y 7 canceladas.
- **Consecuencias y trade-offs:** los POST de un mismo cliente se serializan, lo cual es aceptable. Los de clientes distintos no se afectan.
- **Dónde se ve:** `TopesRepositorio.buscarEstadoParaActualizar`, prueba `SolicitarCambioTest.Reglas.concurrencia`.

### D-11 Lectura manual del JSON para el 400 en lugar de Bean Validation
- **Tema:** diseño
- **Contexto:** 400 si «falta un campo, o un valor no es un entero positivo».
- **Alternativas consideradas:** un DTO con `@NotNull @Positive Long`. Jackson, por defecto, convierte `"2000000"` y trunca `1.5` a `1`, así que aceptaría valores que el contrato exige rechazar; habría que cambiar la configuración global de Jackson. La otra opción era leer un `JsonNode` y validar el tipo de cada campo.
- **Decisión:** `LectorSolicitud` sobre `JsonNode`, con códigos por campo.
- **Por qué:** cumple el contrato con precisión (lo prueban 7 variantes de valores inválidos) sin efectos sobre el resto de la serialización.
- **Consecuencias y trade-offs:** unas líneas más de código explícito.
- **Dónde se ve:** `web/LectorSolicitud.java`, `SolicitarCambioTest.Forma`.

### D-12 Orden y prioridad de las reglas 422
- **Tema:** diseño
- **Contexto:** varias reglas pueden fallar a la vez y el cliente debe reproducir el mismo resultado.
- **Alternativas consideradas:** devolver solo el primer error; o devolver todos los errores por campo con un código principal.
- **Decisión:** por campo, primero `FUERA_DE_LIMITES` y luego `MULTIPLO_INVALIDO`; si ambos campos son válidos, `TRANSFERENCIA_SUPERA_DIARIO`; al final, `SIN_CAMBIOS`. El código principal es el más grave y `campos` trae el de cada campo.
- **Por qué:** el formulario puede mostrar todos los errores a la vez, y un orden fijo hace que cliente y servidor coincidan.
- **Consecuencias y trade-offs:** el orden es parte del contrato implícito y debe mantenerse en las dos capas (RIESGOS R-07).
- **Dónde se ve:** `ValidadorTopes`, `reglas-topes.ts`.

### D-13 Solo los sufijos de la cuenta y el celular en la base de datos
- **Tema:** seguridad
- **Contexto:** «ni el número de cuenta ni el celular viajan o se registran completos en ninguna capa».
- **Alternativas consideradas:** (a) guardar completo y enmascarar en la API: cumple «no viaja», pero el dato completo existe en una capa más; (b) cifrarlo y guardar el sufijo: más seguro, pero con gestión de llaves que este corte no necesita; (c) guardar solo los últimos 4 dígitos de la cuenta y los últimos 2 del celular.
- **Decisión:** (c). El dato completo vive en el core bancario, no en este servicio.
- **Por qué:** lo que no se tiene no se puede filtrar, ni en la base de datos, ni en los registros, ni en las respuestas.
- **Consecuencias y trade-offs:** si algún día el servicio necesita el dato completo (por ejemplo, para enviar la notificación), debe pedirlo al core en el momento.
- **Dónde se ve:** `schema.sql`, `DatosIniciales`, `Enmascarador`, prueba `sinDatosCompletos`.

### D-14 Higiene de seguridad en las respuestas y los registros
- **Tema:** seguridad
- **Contexto:** datos de clientes y respuestas de error.
- **Alternativas consideradas:** el manejo de errores por defecto de Spring (expone la ruta y, según la configuración, trazas) o un manejador propio.
- **Decisión:** `ManejadorErrores` devuelve siempre `{codigo, mensaje, campos}` sin detalles internos. Los registros enmascaran el `X-Cliente-Id` (`c-••••40`). Las respuestas llevan `Cache-Control: no-store`. El HTML lleva `referrer: no-referrer`.
- **Por qué:** evita filtraciones por el navegador, por proxies intermedios o por los registros.
- **Consecuencias y trade-offs:** diagnosticar requiere correlación por identificador de traza (pendiente).
- **Dónde se ve:** `ManejadorErrores`, `TopesControlador`, `TopesServicio.enmascararId`, `index.html`.

### D-15 Fechas en UTC con un reloj inyectable; se muestran en hora de Colombia
- **Tema:** datos
- **Contexto:** «las fechas se guardan en UTC y se muestran en hora de Colombia»; hay que probar el paso de 24 h.
- **Alternativas consideradas:** `Instant.now()` directo (no se puede probar sin esperar) o un `Clock` inyectable.
- **Decisión:** `TIMESTAMPTZ` en la base de datos, `Instant` en el dominio, `Clock` como bean y `OffsetDateTime` en `America/Bogota` en la respuesta. Se trunca a segundos.
- **Por qué:** las pruebas avanzan el reloj 22 h o 24 h sin esperar, y el cliente recibe la zona explícita.
- **Consecuencias y trade-offs:** el reloj de la vista (`now()`) es otro (RIESGOS R-05).
- **Dónde se ve:** `RelojConfig`, `RelojDePrueba`, `Dtos.colombia`, `formato.ts`.

### D-16 Códigos fuera del contrato, solo para casos excepcionales
- **Tema:** diseño
- **Contexto:** el contrato no cubre un JSON con otro `Content-Type`, rutas inexistentes, errores internos ni el choque con el índice único.
- **Alternativas consideradas:** dejar las respuestas por defecto de Spring (con otro formato de cuerpo) o mantener el formato `{codigo, mensaje, campos}` también para estos casos.
- **Decisión:** 415 `TIPO_NO_SOPORTADO`, 409 `CONFLICTO`, códigos de estado de Spring con `NO_DISPONIBLE`, y 500 `ERROR_INTERNO`.
- **Por qué:** el cliente siempre recibe un cuerpo con el mismo formato.
- **Consecuencias y trade-offs:** son códigos adicionales que hay que acordar si el contrato se formaliza.
- **Dónde se ve:** `ManejadorErrores`.

### D-17 Datos de prueba: borrar y recargar al iniciar, solo en el perfil `local`
- **Tema:** operación
- **Contexto:** «se cargan al iniciar el servicio», y c-2b8e40 depende de la hora de arranque.
- **Alternativas consideradas:** un `data.sql` estático (no puede expresar «2 horas antes del arranque»), cargar solo si la tabla está vacía (el estado dependería de ejecuciones anteriores) o borrar y recargar.
- **Decisión:** `DatosIniciales` borra y recarga en una transacción, encendido solo con el perfil `local`, que es el perfil por defecto. Bloquea (`block`) solo en el `ApplicationRunner`, en el hilo principal y antes de atender peticiones.
- **Por qué:** cada arranque parte del estado del enunciado. Encendido por defecto en todos los ambientes, habría borrado datos reales (RIESGOS R-09).
- **Consecuencias y trade-offs:** es el único `block()` del código, y está fuera del event loop.
- **Dónde se ve:** `config/DatosIniciales.java`, `application-local.yml`.

### D-18 Pool R2DBC de 20 conexiones con adquisición de 2 s
- **Tema:** rendimiento
- **Contexto:** en la versión 1, el pool sin aislamiento se agotó y la espera superó al gateway.
- **Alternativas consideradas:** los valores por defecto (10 conexiones, sin límite claro de adquisición) o un tamaño grande.
- **Decisión:** `max-size: 20` y `max-acquire-time: 2s`, menor que el timeout de 3 s del gateway.
- **Por qué:** si no hay conexión, se falla rápido y de forma controlada antes de que el gateway corte. Sin job, el pool solo atiende peticiones de la API.
- **Consecuencias y trade-offs:** con 3 réplicas son 60 conexiones de 200.
- **Dónde se ve:** `application.yml`.

### D-19 Pruebas del servidor con Testcontainers y PostgreSQL real
- **Tema:** pruebas
- **Contexto:** «cada regla y código de error lleva su prueba», y la lógica depende de SQL, bloqueos y una vista.
- **Alternativas consideradas:** *mocks* del repositorio (no prueban el SQL ni los bloqueos), H2 (otro motor) o Testcontainers.
- **Decisión:** reglas puras en `ValidadorTopesTest` (unitarias) e integración HTTP → servicio → PostgreSQL en `ConsultarTopesTest` y `SolicitarCambioTest`, con el reloj controlable y los datos del enunciado recargados antes de cada prueba.
- **Por qué:** fue la integración real la que encontró el defecto de D-10.
- **Consecuencias y trade-offs:** las pruebas requieren Docker y tardan unos 15 s en arrancar el contenedor.
- **Dónde se ve:** `api/src/test`. Son 45 pruebas.

### D-20 Testcontainers 1.21.4 fijado en el pom
- **Tema:** pruebas
- **Contexto:** la versión que trae Spring Boot 3.4.1 no se comunica con Docker Engine 29, que exige la API ≥ 1.44.
- **Alternativas consideradas:** configurar `api.version` en `~/.docker-java.properties`, que depende de cada equipo, o subir Testcontainers.
- **Decisión:** `testcontainers.version=1.21.4`.
- **Por qué:** funciona en cualquier equipo sin configuración local.
- **Consecuencias y trade-offs:** se aparta de la versión gestionada por Spring Boot; hay que revisarlo al subir Boot.
- **Dónde se ve:** `api/pom.xml`.

### D-21 Medición de rendimiento con autocannon, usando p97,5 como cota
- **Tema:** rendimiento
- **Contexto:** p95 ≤ 150 ms con 50 usuarios concurrentes en el endpoint más exigido (GET).
- **Alternativas consideradas:** k6 (umbrales declarativos con p95 nativo, pero hay que instalarlo) o autocannon con npx (sin instalación, aunque no reporta p95).
- **Decisión:** autocannon con 50 conexiones durante 20 s, rotando los 5 clientes, y falla si p97,5 > 150 ms.
- **Por qué:** no hay que instalar nada, y si p97,5 cumple, p95 también cumple.
- **Consecuencias y trade-offs:** es una medición local con la base de datos en el mismo equipo. No representa la red ni el volumen de producción (ver INCIDENTE §7). Resultado: p50 11 ms, p90 25 ms, p97,5 41 ms, p99 71 ms y 3.215 req/s sin errores. El máximo de 1,5 s corresponde al calentamiento de la JVM.
- **Dónde se ve:** `perf/get-topes.mjs`, README.

### D-22 Angular 21 standalone con signals y sin zone.js
- **Tema:** stack
- **Contexto:** se exige Angular 17+ y está instalada la CLI 21.
- **Alternativas consideradas:** Angular 17 con NgModules y zone.js (más antiguo y con menos soporte) o la versión 21 por defecto.
- **Decisión:** Angular 21 con componentes standalone, signals y detección de cambios sin zone.js.
- **Por qué:** cumple «17+» con el modelo recomendado hoy y con menos código.
- **Consecuencias y trade-offs:** sin zone.js, los efectos posteriores al render necesitan `afterNextRender`. Un defecto de foco se debió justamente a eso y se corrigió (D-27).
- **Dónde se ve:** `web/`.

### D-23 Formulario con signals en lugar de Reactive Forms
- **Tema:** patrón
- **Contexto:** la validación debe ser la del servidor, con errores del servidor por campo.
- **Alternativas consideradas:** Reactive Forms con validadores (un validador de grupo para reglas cruzadas y `setErrors` para los errores del servidor, que se mezclan con el estado del formulario) o signals con una función de validación pura.
- **Decisión:** signals para el texto de cada campo, `computed` que llama a `validarSolicitud` y una señal aparte para los errores del servidor.
- **Por qué:** toda la lógica vive en `reglas-topes.ts`, se prueba sin el DOM y es el espejo exacto de `ValidadorTopes`.
- **Consecuencias y trade-offs:** el estado «tocado» se maneja a mano.
- **Dónde se ve:** `cambiar-topes-form.ts`, `reglas-topes.ts`.

### D-24 Campo de texto con `inputmode="numeric"` en lugar de `type="number"`
- **Tema:** diseño
- **Contexto:** los montos son de millones de pesos.
- **Alternativas consideradas:** `type="number"` (sin separadores de miles, cambia el valor con la rueda del mouse, admite `e` y lectores de pantalla lo anuncian de forma inconsistente) o texto con teclado numérico.
- **Decisión:** texto con `inputmode="numeric"` que acepta `2.000.000`, `2 000 000` o `$2.000.000`.
- **Por qué:** el cliente lee y escribe montos como en Colombia. `leerMonto` aplica la misma noción de «entero positivo» que el servidor.
- **Consecuencias y trade-offs:** la conversión es propia, con pruebas en `reglas-topes.spec.ts`.
- **Dónde se ve:** `cambiar-topes-form.html`, `leerMonto`.

### D-25 La identidad la pone el proxy, como la puerta de enlace
- **Tema:** seguridad
- **Contexto:** «la pantalla trabaja con la sesión simulada del cliente c-2b8e40», y el servicio se identifica por `X-Cliente-Id`.
- **Alternativas consideradas:** un interceptor HTTP en Angular que agregue la cabecera (el cliente decidiría quién es, algo que en producción nunca debe pasar) o el proxy de desarrollo agregando la cabecera.
- **Decisión:** `proxy.conf.json` agrega `X-Cliente-Id: c-2b8e40`.
- **Por qué:** el código del cliente queda igual al de producción, donde la puerta de enlace autentica y propaga la identidad.
- **Consecuencias y trade-offs:** para simular otro cliente hay que editar `proxy.conf.json` y reiniciar `ng serve`.
- **Dónde se ve:** `web/proxy.conf.json`, `TopesApiService`.

### D-26 Nada en el almacenamiento del navegador y nada viejo presentado como vigente
- **Tema:** seguridad
- **Contexto:** requisito explícito y causa contribuyente del incidente (L14, L17, L30).
- **Alternativas consideradas:** una caché en `sessionStorage` para tolerar fallos (repite el error de la versión 1) o datos solo en memoria.
- **Decisión:** los datos viven en signals. Si la API falla, se borran y se muestra el error con un botón para reintentar. Lo solicitado se muestra como «cambio programado» con su fecha, y la pantalla se recarga desde la API después de enviar.
- **Por qué:** un error honesto es mejor que un tope falso; así se evitan las 2.341 quejas.
- **Consecuencias y trade-offs:** si la API no responde, el portal no muestra topes.
- **Dónde se ve:** `MisTopes.cargar`, pruebas de almacenamiento vacío (unitarias y e2e).

### D-27 Patrones de accesibilidad (WCAG 2.2 AA)
- **Tema:** diseño
- **Contexto:** WCAG 2.2 AA, desde 360 px, en Chrome, Edge y Firefox.
- **Alternativas consideradas:** una librería de componentes (Angular Material) o HTML semántico propio.
- **Decisión:** HTML semántico con estos elementos:
  - `label` asociado a cada campo, ayuda y error unidos con `aria-describedby`, y `aria-invalid`;
  - foco en el primer error al enviar y en el aviso de resultado después de dibujarlo (`afterNextRender`);
  - `role="status"` y `role="alert"` para anunciar cambios;
  - `aria-disabled` en lugar de `disabled` mientras se envía, para que el botón no pierda el foco;
  - contraste verificado (texto 7:1 y controles 4,8:1), foco visible de 3 px, objetivos de 44 px, enlace para saltar al contenido y `lang="es-CO"`.
- **Por qué:** sin dependencias pesadas y con control de cada detalle. Las pruebas encontraron dos defectos reales: el error que aparecía al salir del campo desplazaba el botón y el clic se perdía (se corrigió reservando el espacio del mensaje), y el foco no llegaba al error en Firefox (se corrigió moviéndolo en la tarea siguiente).
- **Consecuencias y trade-offs:** la revisión automática no reemplaza una prueba con lectores de pantalla reales (ver «qué no probé»).
- **Dónde se ve:** `cambiar-topes-form.*`, `mis-topes.*`, `styles.css`.

### D-28 Pruebas del cliente: Vitest con HttpTestingController, y Playwright con axe y la API simulada
- **Tema:** pruebas
- **Contexto:** se piden pruebas del cliente y una revisión automática de accesibilidad.
- **Alternativas consideradas:** Karma y Jasmine (deprecado y más lento) o Vitest, que es el ejecutor por defecto en Angular 21. Para e2e: contra la API real (frágil, porque depende de los datos) o con `page.route`.
- **Decisión:**
  - 38 pruebas en Vitest: las reglas y el componente completo con `HttpTestingController`;
  - Playwright con `@axe-core/playwright` y las etiquetas WCAG 2.0, 2.1 y 2.2 A/AA en 4 estados de la pantalla, más 360 px, teclado y almacenamiento vacío, con la API simulada;
  - una verificación manual contra la API real en el navegador.
- **Por qué:** las pruebas son deterministas y rápidas, y la integración real se verificó aparte (donde apareció el defecto de foco del aviso).
- **Consecuencias y trade-offs:** no hay una prueba e2e automatizada contra la API real.
- **Dónde se ve:** `web/src/**/*.spec.ts`, `web/e2e/`, `web/playwright.config.ts`.

### D-29 Firefox en la imagen oficial de Playwright con Docker
- **Tema:** pruebas
- **Contexto:** Smart App Control de Windows bloquea el `firefox.exe` sin firma que descarga Playwright.
- **Alternativas consideradas:** desactivar la protección del sistema (descartado), documentar que no se probó, o ejecutar Firefox en un contenedor Linux.
- **Decisión:** `npm run e2e:firefox` ejecuta las mismas pruebas en `mcr.microsoft.com/playwright:v<versión>-noble`, con `node_modules` propios del contenedor.
- **Por qué:** cubre los tres navegadores pedidos sin tocar la seguridad del equipo. El resultado es 7/7 en cada uno.
- **Consecuencias y trade-offs:** es Firefox en Linux, no en Windows. La aserción de foco usa `document.activeElement` porque Firefox headless marca la ventana como inactiva cuando corre en paralelo.
- **Dónde se ve:** `web/e2e/firefox-docker.mjs`.

### D-30 npm 11 mediante npx
- **Tema:** operación
- **Contexto:** npm 10.9.3 falla con `Cannot read properties of null (reading 'edgesOut')` al resolver las dependencias opcionales de Vitest.
- **Alternativas consideradas:** `--legacy-peer-deps` (cambia la resolución de dependencias) o actualizar npm globalmente (toca el equipo).
- **Decisión:** `npx npm@11 install` y `npx npm@11 ci`, documentados en el README.
- **Por qué:** no modifica el equipo y el lockfile queda correcto para todas las plataformas.
- **Consecuencias y trade-offs:** hay un paso extra documentado.
- **Dónde se ve:** README.

### D-31 Git: rama por parte, PR con merge commit, Conventional Commits y SemVer
- **Tema:** proceso
- **Contexto:** «commits pequeños y descriptivos (la historia de commits se revisa)».
- **Alternativas consideradas:** todo en `main` (sin revisión), o PR con *squash* (pierde los commits pequeños que se evalúan); o ramas con PR y *merge commit*.
- **Decisión:**
  - `main` como base y una rama por parte (`feat/api`, `feat/web`, `docs/analisis`), cada una con su PR fusionado con *merge commit*;
  - Conventional Commits en español;
  - SemVer 0.x durante la construcción: `v0.1.0` (API), `v0.2.0` (pantalla) y `v1.0.0` (entrega completa);
  - CHANGELOG en formato Keep a Changelog y una sola versión para el monorepo.
- **Por qué:** la historia muestra el orden real del trabajo y cada parte es revisable por separado.
- **Consecuencias y trade-offs:** una versión común obliga a subir la versión de la API aunque solo cambie la pantalla. Lo acepto porque se entregan juntas.
- **Dónde se ve:** historia de Git, etiquetas, `CHANGELOG.md`.

### D-32 Monorepo con `api/`, `web/` y `perf/`
- **Tema:** arquitectura
- **Contexto:** se entrega un solo repositorio.
- **Alternativas consideradas:** dos repositorios, o un monorepo con un orquestador (Nx).
- **Decisión:** carpetas simples, cada una con su herramienta nativa.
- **Por qué:** es la forma más simple de recorrer el proyecto en la sustentación, y las dos partes cambian juntas.
- **Consecuencias y trade-offs:** no hay un comando único que pruebe todo: son dos comandos, uno por capa, documentados.
- **Dónde se ve:** raíz del repositorio.

### D-33 Lo que decidí no hacer
- **Tema:** otro
- **Contexto:** el enunciado pide un solo corte vertical sin extras.
- **Alternativas consideradas:** agregar cada elemento siguiente frente a dejarlo fuera.
- **Decisión:** no incluí:
  - autenticación ni la puerta de enlace (las simula el proxy);
  - la notificación al celular ni un endpoint para cancelar el programado (RIESGOS R-01);
  - Flyway (D-05), CI, OpenAPI ni una caché de GET (no hace falta con 41 ms);
  - el job de aplicación (D-07);
  - una pantalla para que Riesgo edite límites.
- **Por qué:** «no se esperan más endpoints, pantallas o entidades de los indicados», y el tiempo era limitado.
- **Consecuencias y trade-offs:** quedan como trabajo futuro, priorizado abajo.
- **Dónde se ve:** esta sección y «Si tuviera más tiempo».

## Qué probé, qué no y por qué

**Probé:**
- **API (45 pruebas, `mvnw test`):**
  - cada código de error (400, 404 y los cuatro 422) y cada regla de negocio;
  - el paso de las 24 h con reloj controlable, el caso mixto, el reemplazo y la cancelación del programado, y la consolidación del vencido;
  - la concurrencia de 8 POST simultáneos;
  - límites leídos de la base de datos, la vista `topes_vigentes` y que la cuenta y el celular nunca salgan completos.
- **Cliente (38 pruebas, `npm test`):**
  - todas las reglas espejo;
  - los estados de carga, error, envío y resultado;
  - los errores 422 y 404 del servidor junto al campo;
  - el foco y el almacenamiento vacío.
- **Accesibilidad (21 ejecuciones, Playwright con axe):** sin violaciones WCAG 2.2 AA en 4 estados, 360 px sin desplazamiento horizontal y operación con teclado, en Chrome, Edge y Firefox.
- **Rendimiento:** GET con 50 conexiones, p97,5 de 41 ms.
- **Integración manual:** pantalla, proxy, API y PostgreSQL, con un aumento programado y una reducción que cancela el pendiente, en el navegador.

**No probé:**
- **Lectores de pantalla reales (NVDA, JAWS, VoiceOver):** axe detecta alrededor de la mitad de los problemas WCAG; queda pendiente una revisión manual.
- **Carga de POST y el escenario de junio a escala (250.000 programados):** requiere un ambiente con 3 réplicas. El plan está en INCIDENTE §7.
- **Firefox en Windows:** bloqueado por la política del sistema; se probó Firefox en Linux.
- **e2e automatizado contra la API real:** se verificó a mano. Automatizarlo requiere reiniciar los datos entre pruebas.
- **Desfase de reloj entre la aplicación y PostgreSQL:** sin infraestructura para simularlo (RIESGOS R-05).

## Lo que dejé fuera y por qué

- **Notificación al celular y cancelación del aumento:** es la mitigación más valiosa contra el fraude con sesión robada, pero agrega un endpoint y una integración que el enunciado no pide.
- **Flyway:** no hay esquema previo. Se necesita en el primer cambio de esquema (está en GUIA-EXTENSION).
- **CI (GitHub Actions):** no se pide; el README deja los comandos listos para llevarlos a CI.
- **`lock_timeout` y `statement_timeout`:** son baratos, pero quedaron fuera por tiempo (RIESGOS R-08).
- **Endpoint o pantalla para que Riesgo edite límites:** fuera del alcance; hoy es un `UPDATE` directo (S-14).

## Si tuviera más tiempo

1. Notificación al celular en cada aumento (patrón *outbox*) y endpoint para cancelar el programado. Para aumentos, segundo factor.
2. `lock_timeout` y `statement_timeout` en la conexión, más métricas de adquisición del pool y esperas por bloqueo, con alertas.
3. Flyway con la migración inicial y una prueba de arranque con el perfil `prod`.
4. Política para límites rebajados por debajo de un programado (RIESGOS R-04).
5. Un archivo de casos de validación compartido entre `ValidadorTopesTest` y `reglas-topes.spec.ts`.
6. CI con los cuatro comandos de prueba (incluido Firefox) y la medición de rendimiento con umbral.
7. Prueba de carga del escenario de junio en preproducción y prueba de contrato con transferencias.
