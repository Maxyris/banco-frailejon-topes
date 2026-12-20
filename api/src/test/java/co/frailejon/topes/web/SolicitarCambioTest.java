package co.frailejon.topes.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.test.web.reactive.server.WebTestClient;

import co.frailejon.topes.PruebaIntegracion;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

@DisplayName("POST /api/v1/topes/solicitudes")
class SolicitarCambioTest extends PruebaIntegracion {

    @Autowired
    DatabaseClient db;

    private WebTestClient.ResponseSpec post(String clienteId, String json) {
        var req = web.post().uri("/api/v1/topes/solicitudes").contentType(MediaType.APPLICATION_JSON);
        if (clienteId != null) {
            req = req.header("X-Cliente-Id", clienteId);
        }
        return req.bodyValue(json).exchange();
    }

    private WebTestClient.BodyContentSpec get(String clienteId) {
        return web.get().uri("/api/v1/topes").header("X-Cliente-Id", clienteId).exchange()
                .expectStatus().isOk().expectBody();
    }

    private long contar(String clienteId, String estado) {
        return db.sql("SELECT count(*) FROM solicitud_cambio_tope WHERE cliente_id = :c AND estado = :e")
                .bind("c", clienteId).bind("e", estado)
                .map(f -> f.get(0, Long.class)).one().block();
    }

    @Nested
    @DisplayName("Reglas de negocio")
    class Reglas {

        @Test
        @DisplayName("Reducción: rige desde que se registra (APLICADA) y GET la muestra de inmediato")
        void reduccionAplicada() {
            post("c-7f3a91", "{\"topeDiario\":2000000,\"topePorTransferencia\":800000}")
                    .expectStatus().isCreated()
                    .expectHeader().valueEquals("Cache-Control", "no-store")
                    .expectBody()
                    .jsonPath("$.id").isNotEmpty()
                    .jsonPath("$.estado").isEqualTo("APLICADA")
                    .jsonPath("$.topeDiario").isEqualTo(2_000_000)
                    .jsonPath("$.topePorTransferencia").isEqualTo(800_000)
                    .jsonPath("$.registradaEn").isEqualTo("2026-12-18T10:00:00-05:00")
                    .jsonPath("$.rigeDesde").isEqualTo("2026-12-18T10:00:00-05:00");

            get("c-7f3a91")
                    .jsonPath("$.vigentes.topeDiario").isEqualTo(2_000_000)
                    .jsonPath("$.vigentes.topePorTransferencia").isEqualTo(800_000)
                    .jsonPath("$.cambioProgramado").isEmpty();
        }

        @Test
        @DisplayName("Aumento: queda PROGRAMADA a 24 horas y los vigentes no cambian")
        void aumentoProgramado() {
            post("c-7f3a91", "{\"topeDiario\":4000000,\"topePorTransferencia\":1500000}")
                    .expectStatus().isCreated()
                    .expectBody()
                    .jsonPath("$.estado").isEqualTo("PROGRAMADA")
                    .jsonPath("$.registradaEn").isEqualTo("2026-12-18T10:00:00-05:00")
                    .jsonPath("$.rigeDesde").isEqualTo("2026-12-19T10:00:00-05:00");

            get("c-7f3a91")
                    .jsonPath("$.vigentes.topeDiario").isEqualTo(3_000_000)
                    .jsonPath("$.cambioProgramado.topeDiario").isEqualTo(4_000_000)
                    .jsonPath("$.cambioProgramado.rigeDesde").isEqualTo("2026-12-19T10:00:00-05:00");

            reloj.avanzar(Duration.ofHours(24));
            get("c-7f3a91").jsonPath("$.vigentes.topeDiario").isEqualTo(4_000_000);
        }

        @Test
        @DisplayName("Mixta (sube uno y baja el otro): toda la solicitud es un aumento programado")
        void mixtaEsAumento() {
            post("c-7f3a91", "{\"topeDiario\":4000000,\"topePorTransferencia\":500000}")
                    .expectStatus().isCreated()
                    .expectBody().jsonPath("$.estado").isEqualTo("PROGRAMADA");
            get("c-7f3a91").jsonPath("$.vigentes.topePorTransferencia").isEqualTo(1_000_000);
        }

        @Test
        @DisplayName("Un nuevo aumento reemplaza al programado: máximo uno por cliente y reinicia las 24 horas")
        void nuevoAumentoReemplaza() {
            post("c-2b8e40", "{\"topeDiario\":12000000,\"topePorTransferencia\":4000000}")
                    .expectStatus().isCreated()
                    .expectBody().jsonPath("$.estado").isEqualTo("PROGRAMADA");

            get("c-2b8e40")
                    .jsonPath("$.cambioProgramado.topeDiario").isEqualTo(12_000_000)
                    .jsonPath("$.cambioProgramado.rigeDesde").isEqualTo("2026-12-19T10:00:00-05:00");
            assertThat(contar("c-2b8e40", "PROGRAMADA")).isEqualTo(1);
            assertThat(contar("c-2b8e40", "CANCELADA")).isEqualTo(1);
        }

        @Test
        @DisplayName("Una reducción con un aumento pendiente rige ya y cancela el aumento")
        void reduccionCancelaAumento() {
            post("c-2b8e40", "{\"topeDiario\":5000000,\"topePorTransferencia\":2000000}")
                    .expectStatus().isCreated()
                    .expectBody().jsonPath("$.estado").isEqualTo("APLICADA");

            get("c-2b8e40")
                    .jsonPath("$.vigentes.topeDiario").isEqualTo(5_000_000)
                    .jsonPath("$.cambioProgramado").isEmpty();
            assertThat(contar("c-2b8e40", "PROGRAMADA")).isZero();
        }

        @Test
        @DisplayName("Un aumento vencido se consolida al escribir y la nueva solicitud se compara contra él")
        void consolidaVencido() {
            // c-5e0a17 tiene vigente 4.000.000 / 1.500.000 por un aumento del 10 de diciembre
            post("c-5e0a17", "{\"topeDiario\":3000000,\"topePorTransferencia\":1500000}")
                    .expectStatus().isCreated()
                    .expectBody().jsonPath("$.estado").isEqualTo("APLICADA");
            assertThat(contar("c-5e0a17", "APLICADA")).isEqualTo(2);
            get("c-5e0a17").jsonPath("$.vigentes.topeDiario").isEqualTo(3_000_000);
        }

        @Test
        @DisplayName("Solicitudes concurrentes del mismo cliente: queda un solo cambio programado")
        void concurrencia() {
            List<Integer> estados = Flux.range(1, 8)
                    .flatMap(i -> Mono.fromCallable(() -> post("c-7f3a91",
                                    "{\"topeDiario\":" + (3_000_000 + i * 10_000) + ",\"topePorTransferencia\":1000000}")
                                    .returnResult(String.class).getStatus().value())
                            .subscribeOn(Schedulers.boundedElastic()))
                    .collectList().block();
            assertThat(estados).containsOnly(201);
            assertThat(contar("c-7f3a91", "PROGRAMADA")).isEqualTo(1);
            assertThat(contar("c-7f3a91", "CANCELADA")).isEqualTo(7);
        }
    }

    @Nested
    @DisplayName("422 según los límites del segmento")
    class Limites {

        @Test
        @DisplayName("FUERA_DE_LIMITES por encima del máximo diario del segmento (CLASICO, 6.000.000)")
        void porEncimaDelMaximo() {
            post("c-7f3a91", "{\"topeDiario\":6000000,\"topePorTransferencia\":1000000}")
                    .expectStatus().isEqualTo(422)
                    .expectBody()
                    .jsonPath("$.codigo").isEqualTo("FUERA_DE_LIMITES")
                    .jsonPath("$.mensaje").isNotEmpty()
                    .jsonPath("$.campos[0].campo").isEqualTo("topeDiario")
                    .jsonPath("$.campos[0].codigo").isEqualTo("FUERA_DE_LIMITES");
        }

        @Test
        @DisplayName("FUERA_DE_LIMITES por debajo del mínimo")
        void porDebajoDelMinimo() {
            post("c-7f3a91", "{\"topeDiario\":3000000,\"topePorTransferencia\":50000}")
                    .expectStatus().isEqualTo(422)
                    .expectBody()
                    .jsonPath("$.codigo").isEqualTo("FUERA_DE_LIMITES")
                    .jsonPath("$.campos[0].campo").isEqualTo("topePorTransferencia");
        }

        @Test
        @DisplayName("FUERA_DE_LIMITES usa los límites del segmento del cliente (PRIVADO admite 80.000.000)")
        void limitesPorSegmento() {
            post("c-91d6c2", "{\"topeDiario\":80000000,\"topePorTransferencia\":40000000}")
                    .expectStatus().isCreated();
            post("c-3d4f88", "{\"topeDiario\":20010000,\"topePorTransferencia\":10000000}")
                    .expectStatus().isEqualTo(422)
                    .expectBody().jsonPath("$.codigo").isEqualTo("FUERA_DE_LIMITES");
        }

        @Test
        @DisplayName("MULTIPLO_INVALIDO cuando un tope no es múltiplo de 10.000")
        void multiplo() {
            post("c-7f3a91", "{\"topeDiario\":2005000,\"topePorTransferencia\":800000}")
                    .expectStatus().isEqualTo(422)
                    .expectBody()
                    .jsonPath("$.codigo").isEqualTo("MULTIPLO_INVALIDO")
                    .jsonPath("$.campos[0].campo").isEqualTo("topeDiario")
                    .jsonPath("$.campos[0].codigo").isEqualTo("MULTIPLO_INVALIDO");
        }

        @Test
        @DisplayName("TRANSFERENCIA_SUPERA_DIARIO cuando el tope por transferencia es mayor que el diario")
        void transferenciaSuperaDiario() {
            post("c-7f3a91", "{\"topeDiario\":1000000,\"topePorTransferencia\":1500000}")
                    .expectStatus().isEqualTo(422)
                    .expectBody()
                    .jsonPath("$.codigo").isEqualTo("TRANSFERENCIA_SUPERA_DIARIO")
                    .jsonPath("$.campos[0].campo").isEqualTo("topePorTransferencia");
        }

        @Test
        @DisplayName("SIN_CAMBIOS cuando los dos valores son iguales a los vigentes")
        void sinCambios() {
            post("c-7f3a91", "{\"topeDiario\":3000000,\"topePorTransferencia\":1000000}")
                    .expectStatus().isEqualTo(422)
                    .expectBody()
                    .jsonPath("$.codigo").isEqualTo("SIN_CAMBIOS")
                    .jsonPath("$.campos").isEmpty();
            assertThat(contar("c-7f3a91", "APLICADA")).isZero();
        }
    }

    @Nested
    @DisplayName("400 VALIDACION y 404")
    class Forma {

        @Test
        @DisplayName("400 VALIDACION si falta un campo")
        void faltaCampo() {
            post("c-7f3a91", "{\"topeDiario\":2000000}")
                    .expectStatus().isBadRequest()
                    .expectBody()
                    .jsonPath("$.codigo").isEqualTo("VALIDACION")
                    .jsonPath("$.campos[0].campo").isEqualTo("topePorTransferencia")
                    .jsonPath("$.campos[0].codigo").isEqualTo("REQUERIDO");
        }

        @ParameterizedTest(name = "topeDiario = {0}")
        @ValueSource(strings = {"\"2000000\"", "2000000.5", "-2000000", "0", "true", "null", "99999999999999999999"})
        @DisplayName("400 VALIDACION si un valor no es un entero positivo")
        void noEnteroPositivo(String valor) {
            post("c-7f3a91", "{\"topeDiario\":" + valor + ",\"topePorTransferencia\":800000}")
                    .expectStatus().isBadRequest()
                    .expectBody()
                    .jsonPath("$.codigo").isEqualTo("VALIDACION")
                    .jsonPath("$.campos[0].campo").isEqualTo("topeDiario");
        }

        @Test
        @DisplayName("400 VALIDACION con JSON mal formado o cuerpo vacío")
        void jsonInvalido() {
            post("c-7f3a91", "{topeDiario:").expectStatus().isBadRequest()
                    .expectBody().jsonPath("$.codigo").isEqualTo("VALIDACION");
            post("c-7f3a91", "").expectStatus().isBadRequest()
                    .expectBody().jsonPath("$.codigo").isEqualTo("VALIDACION");
            post("c-7f3a91", "[1,2]").expectStatus().isBadRequest()
                    .expectBody().jsonPath("$.codigo").isEqualTo("VALIDACION");
        }

        @Test
        @DisplayName("404 CLIENTE_NO_ENCONTRADO sin cabecera o con un cliente desconocido")
        void clienteNoEncontrado() {
            post(null, "{\"topeDiario\":2000000,\"topePorTransferencia\":800000}")
                    .expectStatus().isNotFound()
                    .expectBody().jsonPath("$.codigo").isEqualTo("CLIENTE_NO_ENCONTRADO");
            post("c-desconocido", "{\"topeDiario\":2000000,\"topePorTransferencia\":800000}")
                    .expectStatus().isNotFound()
                    .expectBody().jsonPath("$.codigo").isEqualTo("CLIENTE_NO_ENCONTRADO");
        }

        @Test
        @DisplayName("400 VALIDACION lista el error de cada campo inválido")
        void listaCadaCampo() {
            Map<?, ?> cuerpo = post("c-7f3a91", "{\"topeDiario\":\"x\",\"topePorTransferencia\":\"y\"}")
                    .expectStatus().isBadRequest()
                    .expectBody(Map.class).returnResult().getResponseBody();
            assertThat((List<?>) cuerpo.get("campos")).hasSize(2);
        }
    }
}
