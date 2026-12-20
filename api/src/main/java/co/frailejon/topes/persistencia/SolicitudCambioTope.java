package co.frailejon.topes.persistencia;

import java.time.Instant;
import java.util.UUID;

import co.frailejon.topes.dominio.EstadoSolicitud;
import co.frailejon.topes.dominio.Topes;

/**
 * Entidad SolicitudCambioTope: valores solicitados, estado, momento de registro y desde
 * cuándo rige. Las fechas son instantes UTC.
 */
public record SolicitudCambioTope(
        UUID id,
        String clienteId,
        long topeDiario,
        long topeTransferencia,
        EstadoSolicitud estado,
        Instant registradaEn,
        Instant rigeDesde) {

    public Topes topes() {
        return new Topes(topeDiario, topeTransferencia);
    }

    public boolean rigeEn(Instant momento) {
        return !rigeDesde.isAfter(momento);
    }
}
