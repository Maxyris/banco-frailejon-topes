package co.frailejon.topes.web;

import static co.frailejon.topes.dominio.ErrorCampo.TOPE_DIARIO;
import static co.frailejon.topes.dominio.ErrorCampo.TOPE_POR_TRANSFERENCIA;

import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;

import co.frailejon.topes.dominio.ErrorCampo;
import co.frailejon.topes.dominio.ErrorNegocio;
import co.frailejon.topes.dominio.Topes;

/**
 * Valida la forma del cuerpo (respuesta 400 VALIDACION). Se lee el JSON a mano en lugar de
 * enlazarlo a un objeto porque Jackson, por defecto, acepta "2000000" o 1.5 como números y
 * ocultaría valores que el contrato exige rechazar.
 */
final class LectorSolicitud {

    static final String REQUERIDO = "REQUERIDO";
    static final String ENTERO_POSITIVO = "ENTERO_POSITIVO";

    private LectorSolicitud() {
    }

    static Topes leer(JsonNode cuerpo) {
        if (cuerpo == null || !cuerpo.isObject()) {
            throw ErrorNegocio.validacion("El cuerpo debe ser un objeto JSON con topeDiario y topePorTransferencia.",
                    List.of());
        }
        List<ErrorCampo> errores = new ArrayList<>(2);
        Long diario = entero(cuerpo, TOPE_DIARIO, errores);
        Long transferencia = entero(cuerpo, TOPE_POR_TRANSFERENCIA, errores);
        if (!errores.isEmpty()) {
            throw ErrorNegocio.validacion("Revisa los campos marcados: deben ser enteros positivos.", errores);
        }
        return new Topes(diario, transferencia);
    }

    private static Long entero(JsonNode cuerpo, String campo, List<ErrorCampo> errores) {
        JsonNode valor = cuerpo.get(campo);
        if (valor == null || valor.isNull()) {
            errores.add(new ErrorCampo(campo, REQUERIDO));
            return null;
        }
        if (!valor.isIntegralNumber() || !valor.canConvertToLong() || valor.asLong() <= 0) {
            errores.add(new ErrorCampo(campo, ENTERO_POSITIVO));
            return null;
        }
        return valor.asLong();
    }
}
