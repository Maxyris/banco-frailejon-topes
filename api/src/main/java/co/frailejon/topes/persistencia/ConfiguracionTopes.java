package co.frailejon.topes.persistencia;

import java.time.Instant;

import co.frailejon.topes.dominio.Topes;

/**
 * Entidad ConfiguracionTopes: segmento, cuenta y celular (solo sufijos) y los topes base
 * del cliente. Los topes vigentes se calculan combinando esta fila con el cambio programado
 * cuya fecha rigeDesde ya pasó.
 */
public record ConfiguracionTopes(
        String clienteId,
        String segmento,
        String cuentaUltimos4,
        String celularUltimos2,
        long topeDiario,
        long topeTransferencia,
        Instant actualizadoEn) {

    public Topes topes() {
        return new Topes(topeDiario, topeTransferencia);
    }
}
