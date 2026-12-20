package co.frailejon.topes.dominio;

import static co.frailejon.topes.dominio.ErrorCampo.TOPE_DIARIO;
import static co.frailejon.topes.dominio.ErrorCampo.TOPE_POR_TRANSFERENCIA;
import static co.frailejon.topes.dominio.ErrorNegocio.FUERA_DE_LIMITES;
import static co.frailejon.topes.dominio.ErrorNegocio.MULTIPLO_INVALIDO;
import static co.frailejon.topes.dominio.ErrorNegocio.SIN_CAMBIOS;
import static co.frailejon.topes.dominio.ErrorNegocio.TRANSFERENCIA_SUPERA_DIARIO;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Reglas de negocio de una solicitud de cambio (respuestas 422). Función pura, sin E/S.
 * El cliente web aplica las mismas reglas, en el mismo orden, con los límites que entrega GET.
 *
 * <p>Orden: por campo, primero FUERA_DE_LIMITES y luego MULTIPLO_INVALIDO; si ambos campos
 * son válidos, TRANSFERENCIA_SUPERA_DIARIO; por último SIN_CAMBIOS. El código principal es el
 * más grave de los encontrados y {@code campos} lista el error de cada campo.
 */
public final class ValidadorTopes {

    private ValidadorTopes() {
    }

    public static Optional<ErrorNegocio> validar(Topes solicitados, Topes vigentes, Limites limites) {
        List<ErrorCampo> campos = new ArrayList<>(2);
        errorDeCampo(TOPE_DIARIO, solicitados.diario(), limites.maximoDiario(), limites).ifPresent(campos::add);
        errorDeCampo(TOPE_POR_TRANSFERENCIA, solicitados.porTransferencia(), limites.maximoPorTransferencia(), limites)
                .ifPresent(campos::add);

        if (!campos.isEmpty()) {
            boolean hayFueraDeLimites = campos.stream().anyMatch(c -> c.codigo().equals(FUERA_DE_LIMITES));
            return Optional.of(hayFueraDeLimites
                    ? new ErrorNegocio(422, FUERA_DE_LIMITES, "Un tope está fuera de los límites de tu segmento.", campos)
                    : new ErrorNegocio(422, MULTIPLO_INVALIDO,
                            "Los topes deben ser múltiplos de " + limites.multiplo() + " pesos.", campos));
        }
        if (solicitados.porTransferencia() > solicitados.diario()) {
            return Optional.of(new ErrorNegocio(422, TRANSFERENCIA_SUPERA_DIARIO,
                    "El tope por transferencia no puede ser mayor que el tope diario.",
                    List.of(new ErrorCampo(TOPE_POR_TRANSFERENCIA, TRANSFERENCIA_SUPERA_DIARIO))));
        }
        if (solicitados.equals(vigentes)) {
            return Optional.of(new ErrorNegocio(422, SIN_CAMBIOS,
                    "Los valores son iguales a tus topes vigentes.", List.of()));
        }
        return Optional.empty();
    }

    private static Optional<ErrorCampo> errorDeCampo(String campo, long valor, long maximo, Limites limites) {
        if (valor < limites.minimo() || valor > maximo) {
            return Optional.of(new ErrorCampo(campo, FUERA_DE_LIMITES));
        }
        if (valor % limites.multiplo() != 0) {
            return Optional.of(new ErrorCampo(campo, MULTIPLO_INVALIDO));
        }
        return Optional.empty();
    }
}
