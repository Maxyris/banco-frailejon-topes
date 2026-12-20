package co.frailejon.topes.web;

import java.util.regex.Pattern;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.fasterxml.jackson.databind.JsonNode;

import co.frailejon.topes.dominio.ErrorNegocio;
import co.frailejon.topes.servicio.TopesServicio;
import co.frailejon.topes.web.Dtos.SolicitudRespuesta;
import co.frailejon.topes.web.Dtos.TopesRespuesta;
import reactor.core.publisher.Mono;

/**
 * La puerta de enlace autentica y propaga el identificador opaco en X-Cliente-Id; este
 * servicio no recibe tokens. Un identificador ausente o con forma inválida se trata como
 * desconocido (404), sin consultar la base de datos.
 */
@RestController
@RequestMapping(path = "/api/v1/topes", produces = MediaType.APPLICATION_JSON_VALUE)
public class TopesControlador {

    static final String CABECERA_CLIENTE = "X-Cliente-Id";
    private static final Pattern FORMATO_ID = Pattern.compile("^[A-Za-z0-9-]{1,40}$");

    private final TopesServicio servicio;

    public TopesControlador(TopesServicio servicio) {
        this.servicio = servicio;
    }

    @GetMapping
    public Mono<ResponseEntity<TopesRespuesta>> consultar(
            @RequestHeader(name = CABECERA_CLIENTE, required = false) String clienteId) {
        return Mono.fromCallable(() -> validarId(clienteId))
                .flatMap(servicio::consultar)
                .map(v -> ResponseEntity.ok()
                        .cacheControl(CacheControl.noStore())
                        .body(TopesRespuesta.de(v)));
    }

    @PostMapping(path = "/solicitudes", consumes = MediaType.APPLICATION_JSON_VALUE)
    public Mono<ResponseEntity<SolicitudRespuesta>> solicitar(
            @RequestHeader(name = CABECERA_CLIENTE, required = false) String clienteId,
            @RequestBody(required = false) JsonNode cuerpo) {
        return Mono.fromCallable(() -> validarId(clienteId))
                .flatMap(id -> servicio.solicitar(id, LectorSolicitud.leer(cuerpo)))
                .map(s -> ResponseEntity.status(HttpStatus.CREATED)
                        .cacheControl(CacheControl.noStore())
                        .body(SolicitudRespuesta.de(s)));
    }

    private static String validarId(String clienteId) {
        if (clienteId == null || !FORMATO_ID.matcher(clienteId).matches()) {
            throw ErrorNegocio.clienteNoEncontrado();
        }
        return clienteId;
    }
}
