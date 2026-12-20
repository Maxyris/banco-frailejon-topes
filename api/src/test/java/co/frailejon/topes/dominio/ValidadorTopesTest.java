package co.frailejon.topes.dominio;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ValidadorTopesTest {

    private static final Limites CLASICO = new Limites(100_000, 5_000_000, 2_000_000, 10_000);
    private static final Topes VIGENTES = new Topes(3_000_000, 1_000_000);

    private static ErrorNegocio error(long diario, long transferencia) {
        return ValidadorTopes.validar(new Topes(diario, transferencia), VIGENTES, CLASICO).orElseThrow();
    }

    @Test
    @DisplayName("Una solicitud dentro de los límites no tiene errores")
    void solicitudValida() {
        assertThat(ValidadorTopes.validar(new Topes(2_000_000, 800_000), VIGENTES, CLASICO)).isEmpty();
    }

    @Test
    @DisplayName("Los extremos del segmento son válidos")
    void extremosValidos() {
        assertThat(ValidadorTopes.validar(new Topes(5_000_000, 2_000_000), VIGENTES, CLASICO)).isEmpty();
        assertThat(ValidadorTopes.validar(new Topes(100_000, 100_000), VIGENTES, CLASICO)).isEmpty();
    }

    @ParameterizedTest(name = "diario={0}, transferencia={1} -> {2} en {3}")
    @CsvSource({
            "90000,     90000,   FUERA_DE_LIMITES, topeDiario",
            "5010000,   1000000, FUERA_DE_LIMITES, topeDiario",
            "3000000,   2010000, FUERA_DE_LIMITES, topePorTransferencia",
            "3000000,   90000,   FUERA_DE_LIMITES, topePorTransferencia",
    })
    @DisplayName("FUERA_DE_LIMITES por debajo del mínimo o por encima del máximo del segmento")
    void fueraDeLimites(long diario, long transferencia, String codigo, String campo) {
        ErrorNegocio e = error(diario, transferencia);
        assertThat(e.estadoHttp()).isEqualTo(422);
        assertThat(e.codigo()).isEqualTo(codigo);
        assertThat(e.campos()).anySatisfy(c -> {
            assertThat(c.campo()).isEqualTo(campo);
            assertThat(c.codigo()).isEqualTo(codigo);
        });
    }

    @Test
    @DisplayName("MULTIPLO_INVALIDO cuando un tope no es múltiplo de 10.000")
    void multiploInvalido() {
        ErrorNegocio e = error(3_005_000, 1_000_000);
        assertThat(e.codigo()).isEqualTo("MULTIPLO_INVALIDO");
        assertThat(e.campos()).containsExactly(new ErrorCampo("topeDiario", "MULTIPLO_INVALIDO"));
    }

    @Test
    @DisplayName("Con errores distintos en cada campo, FUERA_DE_LIMITES es el código principal y se listan ambos")
    void erroresCombinados() {
        ErrorNegocio e = error(3_005_000, 9_000_000);
        assertThat(e.codigo()).isEqualTo("FUERA_DE_LIMITES");
        assertThat(e.campos()).containsExactly(
                new ErrorCampo("topeDiario", "MULTIPLO_INVALIDO"),
                new ErrorCampo("topePorTransferencia", "FUERA_DE_LIMITES"));
    }

    @Test
    @DisplayName("TRANSFERENCIA_SUPERA_DIARIO cuando el tope por transferencia es mayor que el diario")
    void transferenciaSuperaDiario() {
        ErrorNegocio e = error(1_000_000, 1_500_000);
        assertThat(e.codigo()).isEqualTo("TRANSFERENCIA_SUPERA_DIARIO");
        assertThat(e.campos()).containsExactly(new ErrorCampo("topePorTransferencia", "TRANSFERENCIA_SUPERA_DIARIO"));
    }

    @Test
    @DisplayName("Un tope por transferencia igual al diario es válido")
    void transferenciaIgualDiario() {
        assertThat(ValidadorTopes.validar(new Topes(1_500_000, 1_500_000), VIGENTES, CLASICO)).isEmpty();
    }

    @Test
    @DisplayName("SIN_CAMBIOS cuando los dos valores son iguales a los vigentes")
    void sinCambios() {
        ErrorNegocio e = error(3_000_000, 1_000_000);
        assertThat(e.codigo()).isEqualTo("SIN_CAMBIOS");
        assertThat(e.campos()).isEmpty();
    }

    @Test
    @DisplayName("Aumento si sube cualquiera de los dos topes, aunque el otro baje")
    void clasificacionAumento() {
        assertThat(new Topes(4_000_000, 1_000_000).esAumentoRespectoDe(VIGENTES)).isTrue();
        assertThat(new Topes(4_000_000, 500_000).esAumentoRespectoDe(VIGENTES)).isTrue();
        assertThat(new Topes(3_000_000, 900_000).esAumentoRespectoDe(VIGENTES)).isFalse();
        assertThat(new Topes(2_000_000, 500_000).esAumentoRespectoDe(VIGENTES)).isFalse();
    }
}
