package co.frailejon.topes.persistencia;

import co.frailejon.topes.dominio.Limites;

/**
 * Lo que se sabe de un cliente en una sola lectura: su configuración, los límites de su
 * segmento y, si existe, su cambio programado (vencido o no).
 */
public record EstadoTopesCliente(
        ConfiguracionTopes configuracion,
        Limites limites,
        SolicitudCambioTope programada) {
}
