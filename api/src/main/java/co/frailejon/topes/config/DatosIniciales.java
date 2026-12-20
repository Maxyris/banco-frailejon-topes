package co.frailejon.topes.config;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.reactive.TransactionalOperator;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * Carga los límites y los clientes de prueba del enunciado (sección 4.1) al iniciar.
 * Borra y recarga para que cada arranque parta del mismo estado.
 * La cuenta y el celular se cargan solo con sus últimos dígitos.
 */
@Component
public class DatosIniciales {

    private static final Logger log = LoggerFactory.getLogger(DatosIniciales.class);
    private static final Instant LIMITES_ACTUALIZADOS =
            OffsetDateTime.of(2026, 12, 2, 0, 0, 0, 0, ZoneOffset.ofHours(-5)).toInstant();

    private final DatabaseClient db;
    private final TransactionalOperator tx;
    private final Clock reloj;

    public DatosIniciales(DatabaseClient db, TransactionalOperator tx, Clock reloj) {
        this.db = db;
        this.tx = tx;
        this.reloj = reloj;
    }

    public Mono<Void> cargar() {
        Instant arranque = reloj.instant().truncatedTo(ChronoUnit.SECONDS);
        Mono<Void> limpiar = Flux.concat(
                        ejecutar("DELETE FROM solicitud_cambio_tope"),
                        ejecutar("DELETE FROM configuracion_topes"),
                        ejecutar("DELETE FROM limites_segmento"))
                .then();
        Mono<Void> limites = Flux.concat(
                        limite("CLASICO", 100_000, 5_000_000, 2_000_000),
                        limite("PREFERENTE", 100_000, 20_000_000, 10_000_000),
                        limite("PRIVADO", 100_000, 80_000_000, 40_000_000))
                .then();
        Mono<Void> clientes = Flux.concat(
                        cliente("c-7f3a91", "CLASICO", "4821", "12", 3_000_000, 1_000_000, arranque),
                        cliente("c-2b8e40", "PREFERENTE", "0935", "03", 8_000_000, 3_000_000, arranque),
                        cliente("c-5e0a17", "CLASICO", "3348", "17", 2_000_000, 500_000, arranque),
                        cliente("c-91d6c2", "PRIVADO", "7716", "89", 40_000_000, 20_000_000, arranque),
                        cliente("c-3d4f88", "PREFERENTE", "2290", "45", 20_000_000, 10_000_000, arranque))
                .then();
        Instant registroB8e40 = arranque.minus(Duration.ofHours(2));
        Instant registro5e0a17 = OffsetDateTime.of(2026, 12, 10, 8, 0, 0, 0, ZoneOffset.ofHours(-5)).toInstant();
        Mono<Void> solicitudes = Flux.concat(
                        programada("c-2b8e40", 15_000_000, 5_000_000, registroB8e40),
                        programada("c-5e0a17", 4_000_000, 1_500_000, registro5e0a17))
                .then();

        return limpiar.then(limites).then(clientes).then(solicitudes)
                .as(tx::transactional)
                .doOnSuccess(v -> log.info("Datos iniciales cargados: 3 segmentos, 5 clientes, 2 solicitudes"));
    }

    private Mono<Void> ejecutar(String sql) {
        return db.sql(sql).then();
    }

    private Mono<Void> limite(String segmento, long minimo, long maxDiario, long maxTransferencia) {
        return db.sql("""
                        INSERT INTO limites_segmento
                            (segmento, minimo, maximo_diario, maximo_transferencia, multiplo, actualizado_en)
                        VALUES (:segmento, :minimo, :maxDiario, :maxTransferencia, 10000, :actualizado)
                        """)
                .bind("segmento", segmento)
                .bind("minimo", minimo)
                .bind("maxDiario", maxDiario)
                .bind("maxTransferencia", maxTransferencia)
                .bind("actualizado", LIMITES_ACTUALIZADOS.atOffset(ZoneOffset.UTC))
                .then();
    }

    private Mono<Void> cliente(String id, String segmento, String cuenta4, String celular2,
                               long diario, long transferencia, Instant ahora) {
        return db.sql("""
                        INSERT INTO configuracion_topes
                            (cliente_id, segmento, cuenta_ultimos4, celular_ultimos2,
                             tope_diario, tope_transferencia, actualizado_en)
                        VALUES (:id, :segmento, :cuenta, :celular, :diario, :transferencia, :ahora)
                        """)
                .bind("id", id)
                .bind("segmento", segmento)
                .bind("cuenta", cuenta4)
                .bind("celular", celular2)
                .bind("diario", diario)
                .bind("transferencia", transferencia)
                .bind("ahora", ahora.atOffset(ZoneOffset.UTC))
                .then();
    }

    private Mono<Void> programada(String clienteId, long diario, long transferencia, Instant registrada) {
        return db.sql("""
                        INSERT INTO solicitud_cambio_tope
                            (id, cliente_id, tope_diario, tope_transferencia, estado, registrada_en, rige_desde)
                        VALUES (:id, :clienteId, :diario, :transferencia, 'PROGRAMADA', :registrada, :rige)
                        """)
                .bind("id", UUID.randomUUID())
                .bind("clienteId", clienteId)
                .bind("diario", diario)
                .bind("transferencia", transferencia)
                .bind("registrada", registrada.atOffset(ZoneOffset.UTC))
                .bind("rige", registrada.plus(Duration.ofHours(24)).atOffset(ZoneOffset.UTC))
                .then();
    }

    /**
     * Ejecuta la carga al arrancar. Bloquear aquí es aceptable: corre una sola vez en el hilo
     * principal antes de atender peticiones, nunca en un hilo del event loop.
     */
    @Component
    @ConditionalOnProperty(name = "topes.datos-iniciales.cargar", havingValue = "true")
    static class CargarAlIniciar implements ApplicationRunner {

        private final DatosIniciales datos;

        CargarAlIniciar(DatosIniciales datos) {
            this.datos = datos;
        }

        @Override
        public void run(ApplicationArguments args) {
            datos.cargar().block(Duration.ofSeconds(30));
        }
    }
}
