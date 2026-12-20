package co.frailejon.topes.dominio;

import java.util.List;

/**
 * Error del contrato: lleva el estado HTTP, el código y los errores por campo.
 * No lleva datos del cliente en el mensaje para que nunca terminen en un registro.
 */
public class ErrorNegocio extends RuntimeException {

    public static final String VALIDACION = "VALIDACION";
    public static final String CLIENTE_NO_ENCONTRADO = "CLIENTE_NO_ENCONTRADO";
    public static final String FUERA_DE_LIMITES = "FUERA_DE_LIMITES";
    public static final String MULTIPLO_INVALIDO = "MULTIPLO_INVALIDO";
    public static final String TRANSFERENCIA_SUPERA_DIARIO = "TRANSFERENCIA_SUPERA_DIARIO";
    public static final String SIN_CAMBIOS = "SIN_CAMBIOS";

    private final int estadoHttp;
    private final String codigo;
    private final transient List<ErrorCampo> campos;

    public ErrorNegocio(int estadoHttp, String codigo, String mensaje, List<ErrorCampo> campos) {
        super(mensaje, null, false, false);
        this.estadoHttp = estadoHttp;
        this.codigo = codigo;
        this.campos = List.copyOf(campos);
    }

    public static ErrorNegocio clienteNoEncontrado() {
        return new ErrorNegocio(404, CLIENTE_NO_ENCONTRADO, "No encontramos la información del cliente.", List.of());
    }

    public static ErrorNegocio validacion(String mensaje, List<ErrorCampo> campos) {
        return new ErrorNegocio(400, VALIDACION, mensaje, campos);
    }

    public int estadoHttp() {
        return estadoHttp;
    }

    public String codigo() {
        return codigo;
    }

    public List<ErrorCampo> campos() {
        return campos;
    }
}
