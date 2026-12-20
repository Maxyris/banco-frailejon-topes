package co.frailejon.topes.dominio;

/** Error asociado a un campo del formulario, con el nombre del campo del contrato. */
public record ErrorCampo(String campo, String codigo) {

    public static final String TOPE_DIARIO = "topeDiario";
    public static final String TOPE_POR_TRANSFERENCIA = "topePorTransferencia";
}
