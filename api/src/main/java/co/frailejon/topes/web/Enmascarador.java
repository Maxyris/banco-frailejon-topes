package co.frailejon.topes.web;

/**
 * Formato enmascarado de la cuenta y el celular. Recibe solo los sufijos: el dato completo
 * no existe en este servicio.
 */
final class Enmascarador {

    private Enmascarador() {
    }

    static String cuenta(String ultimos4) {
        return "Ahorros ••••" + ultimos4;
    }

    static String celular(String ultimos2) {
        return "••• ••• ••" + ultimos2;
    }
}
