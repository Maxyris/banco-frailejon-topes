package co.frailejon.topes.dominio;

public enum EstadoSolicitud {
    /** Rige desde que se registró (reducción) o ya se consolidó un aumento vencido. */
    APLICADA,
    /** Aumento registrado que rige 24 horas después. */
    PROGRAMADA,
    /** Cambio programado reemplazado por una solicitud posterior antes de regir. */
    CANCELADA
}
