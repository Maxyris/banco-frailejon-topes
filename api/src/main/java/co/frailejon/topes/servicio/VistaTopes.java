package co.frailejon.topes.servicio;

import co.frailejon.topes.dominio.Limites;
import co.frailejon.topes.dominio.Topes;
import co.frailejon.topes.persistencia.SolicitudCambioTope;

/**
 * Topes de un cliente tal como rigen en un momento dado.
 *
 * @param cambioProgramado aumento que todavía no rige, o {@code null}
 */
public record VistaTopes(
        String segmento,
        String cuentaUltimos4,
        String celularUltimos2,
        Topes vigentes,
        SolicitudCambioTope cambioProgramado,
        Limites limites) {
}
