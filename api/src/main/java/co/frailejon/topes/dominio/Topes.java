package co.frailejon.topes.dominio;

/**
 * Par de topes de un cliente, en pesos enteros.
 */
public record Topes(long diario, long porTransferencia) {

    /** Un aumento es una solicitud que sube al menos uno de los dos topes. */
    public boolean esAumentoRespectoDe(Topes vigentes) {
        return diario > vigentes.diario() || porTransferencia > vigentes.porTransferencia();
    }
}
