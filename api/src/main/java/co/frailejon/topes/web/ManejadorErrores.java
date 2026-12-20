package co.frailejon.topes.web;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebInputException;
import org.springframework.web.server.UnsupportedMediaTypeStatusException;

import co.frailejon.topes.dominio.ErrorNegocio;
import co.frailejon.topes.web.Dtos.ErrorRespuesta;

/**
 * Traduce los errores al cuerpo del contrato { codigo, mensaje, campos }. Nunca devuelve
 * trazas ni detalles internos y nunca registra el cuerpo de la petición.
 */
@RestControllerAdvice
public class ManejadorErrores {

    private static final Logger log = LoggerFactory.getLogger(ManejadorErrores.class);

    @ExceptionHandler(ErrorNegocio.class)
    ResponseEntity<ErrorRespuesta> negocio(ErrorNegocio e) {
        return ResponseEntity.status(e.estadoHttp())
                .body(new ErrorRespuesta(e.codigo(), e.getMessage(), e.campos()));
    }

    /** JSON mal formado o cuerpo vacío. */
    @ExceptionHandler(ServerWebInputException.class)
    ResponseEntity<ErrorRespuesta> entradaInvalida(ServerWebInputException e) {
        return ResponseEntity.badRequest()
                .body(new ErrorRespuesta(ErrorNegocio.VALIDACION, "El cuerpo de la solicitud no es un JSON válido.",
                        List.of()));
    }

    @ExceptionHandler(UnsupportedMediaTypeStatusException.class)
    ResponseEntity<ErrorRespuesta> tipoNoSoportado(UnsupportedMediaTypeStatusException e) {
        return ResponseEntity.status(HttpStatus.UNSUPPORTED_MEDIA_TYPE)
                .body(new ErrorRespuesta("TIPO_NO_SOPORTADO", "Envía el cuerpo como application/json.", List.of()));
    }

    /**
     * Dos solicitudes simultáneas del mismo cliente: el bloqueo de fila las serializa, y el
     * índice único es la última defensa. Se pide reintentar en lugar de responder 500.
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<ErrorRespuesta> conflicto(DataIntegrityViolationException e) {
        log.warn("Conflicto de integridad al registrar una solicitud: {}", e.getClass().getSimpleName());
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new ErrorRespuesta("CONFLICTO", "Otra solicitud está en curso. Intenta de nuevo.", List.of()));
    }

    /** Ruta o método inexistente: se conserva el estado HTTP de Spring. */
    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<ErrorRespuesta> estado(ResponseStatusException e) {
        return ResponseEntity.status(e.getStatusCode())
                .body(new ErrorRespuesta("NO_DISPONIBLE", "Recurso u operación no disponible.", List.of()));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ErrorRespuesta> inesperado(Exception e) {
        log.error("Error inesperado: {}", e.getClass().getName(), e);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(new ErrorRespuesta("ERROR_INTERNO", "No pudimos procesar la solicitud. Intenta más tarde.",
                        List.of()));
    }
}
