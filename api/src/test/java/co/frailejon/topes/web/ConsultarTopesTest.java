package co.frailejon.topes.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.r2dbc.core.DatabaseClient;

import co.frailejon.topes.PruebaIntegracion;

@DisplayName("GET /api/v1/topes")
class ConsultarTopesTest extends PruebaIntegracion {

    @Autowired
    DatabaseClient db;

    @Test
    @DisplayName("Devuelve segmento, datos enmascarados, vigentes, cambio programado y límites")
    void consultaCompleta() {
        web.get().uri("/api/v1/topes").header("X-Cliente-Id", "c-2b8e40")
                .exchange()
                .expectStatus().isOk()
                .expectHeader().valueEquals("Cache-Control", "no-store")
                .expectBody()
                .jsonPath("$.segmento").isEqualTo("PREFERENTE")
                .jsonPath("$.cuenta").isEqualTo("Ahorros ••••0935")
                .jsonPath("$.celularNotificaciones").isEqualTo("••• ••• ••03")
                .jsonPath("$.vigentes.topeDiario").isEqualTo(8_000_000)
                .jsonPath("$.vigentes.topePorTransferencia").isEqualTo(3_000_000)
                .jsonPath("$.cambioProgramado.id").isNotEmpty()
                .jsonPath("$.cambioProgramado.topeDiario").isEqualTo(15_000_000)
                .jsonPath("$.cambioProgramado.topePorTransferencia").isEqualTo(5_000_000)
                // registrada 2 h antes del arranque (08:00) -> rige 24 h después, en hora de Colombia
                .jsonPath("$.cambioProgramado.rigeDesde").isEqualTo("2026-12-19T08:00:00-05:00")
                .jsonPath("$.limites.minimo").isEqualTo(100_000)
                .jsonPath("$.limites.maximoDiario").isEqualTo(20_000_000)
                .jsonPath("$.limites.maximoPorTransferencia").isEqualTo(10_000_000)
                .jsonPath("$.limites.multiplo").isEqualTo(10_000);
    }

    @Test
    @DisplayName("Nunca devuelve la cuenta ni el celular completos")
    void sinDatosCompletos() {
        String cuerpo = web.get().uri("/api/v1/topes").header("X-Cliente-Id", "c-2b8e40")
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class).returnResult().getResponseBody();
        assertThat(cuerpo).doesNotContain("0012", "7781", "3157781203", "315");
    }

    @Test
    @DisplayName("Sin cambio programado, cambioProgramado es null")
    void sinCambioProgramado() {
        web.get().uri("/api/v1/topes").header("X-Cliente-Id", "c-7f3a91")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.cambioProgramado").isEmpty()
                .jsonPath("$.vigentes.topeDiario").isEqualTo(3_000_000);
    }

    @Test
    @DisplayName("Un aumento cuya fecha ya pasó se devuelve como vigente (c-5e0a17, registrado el 10 de diciembre)")
    void aumentoVencidoEsVigente() {
        web.get().uri("/api/v1/topes").header("X-Cliente-Id", "c-5e0a17")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.vigentes.topeDiario").isEqualTo(4_000_000)
                .jsonPath("$.vigentes.topePorTransferencia").isEqualTo(1_500_000)
                .jsonPath("$.cambioProgramado").isEmpty();
    }

    @Test
    @DisplayName("GET devuelve los topes que rigen al momento de la consulta: el aumento rige al cumplir 24 horas")
    void rigeAlCumplirse() {
        reloj.avanzar(Duration.ofHours(22).minusSeconds(1));
        web.get().uri("/api/v1/topes").header("X-Cliente-Id", "c-2b8e40").exchange()
                .expectBody().jsonPath("$.vigentes.topeDiario").isEqualTo(8_000_000);

        reloj.avanzar(Duration.ofSeconds(1));
        web.get().uri("/api/v1/topes").header("X-Cliente-Id", "c-2b8e40").exchange()
                .expectBody()
                .jsonPath("$.vigentes.topeDiario").isEqualTo(15_000_000)
                .jsonPath("$.vigentes.topePorTransferencia").isEqualTo(5_000_000)
                .jsonPath("$.cambioProgramado").isEmpty();
    }

    @Test
    @DisplayName("Un ajuste de Riesgo a los límites se refleja en la siguiente consulta, sin desplegar")
    void limitesDesdeBaseDeDatos() {
        db.sql("UPDATE limites_segmento SET maximo_diario = 25000000 WHERE segmento = 'PREFERENTE'")
                .then().block();
        web.get().uri("/api/v1/topes").header("X-Cliente-Id", "c-2b8e40").exchange()
                .expectBody().jsonPath("$.limites.maximoDiario").isEqualTo(25_000_000);
    }

    @Test
    @DisplayName("La vista topes_vigentes expone a transferencias el aumento vencido sin ningún job")
    void vistaParaTransferencias() {
        Long diario = db.sql("SELECT tope_diario FROM topes_vigentes WHERE cliente_id = 'c-5e0a17'")
                .map(f -> f.get(0, Long.class)).one().block();
        assertThat(diario).isEqualTo(4_000_000L);
    }

    @Test
    @DisplayName("404 CLIENTE_NO_ENCONTRADO sin cabecera X-Cliente-Id")
    void sinCabecera() {
        web.get().uri("/api/v1/topes").exchange()
                .expectStatus().isNotFound()
                .expectBody()
                .jsonPath("$.codigo").isEqualTo("CLIENTE_NO_ENCONTRADO")
                .jsonPath("$.campos").isArray();
    }

    @Test
    @DisplayName("404 CLIENTE_NO_ENCONTRADO con un cliente desconocido o con formato inválido")
    void clienteDesconocido() {
        web.get().uri("/api/v1/topes").header("X-Cliente-Id", "c-000000").exchange()
                .expectStatus().isNotFound()
                .expectBody().jsonPath("$.codigo").isEqualTo("CLIENTE_NO_ENCONTRADO");
        web.get().uri("/api/v1/topes").header("X-Cliente-Id", "' OR 1=1 --").exchange()
                .expectStatus().isNotFound();
    }
}
