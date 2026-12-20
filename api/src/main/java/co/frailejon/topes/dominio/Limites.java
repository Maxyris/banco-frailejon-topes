package co.frailejon.topes.dominio;

/**
 * Límites que fija la Gerencia de Riesgo para un segmento.
 */
public record Limites(long minimo, long maximoDiario, long maximoPorTransferencia, long multiplo) {
}
