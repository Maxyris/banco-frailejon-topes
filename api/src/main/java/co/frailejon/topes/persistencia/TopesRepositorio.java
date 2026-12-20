package co.frailejon.topes.persistencia;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;

import co.frailejon.topes.dominio.EstadoSolicitud;
import co.frailejon.topes.dominio.Limites;
import io.r2dbc.spi.Readable;
import reactor.core.publisher.Mono;

/**
 * Acceso reactivo a ConfiguracionTopes, SolicitudCambioTope y los límites de segmento.
 * SQL explícito con DatabaseClient: la lectura de la pantalla se resuelve en una sola
 * consulta con JOIN, y la escritura bloquea solo la fila del cliente.
 */
@Repository
public class TopesRepositorio {

    private static final String SELECT_ESTADO = """
            SELECT c.cliente_id, c.segmento, c.cuenta_ultimos4, c.celular_ultimos2,
                   c.tope_diario, c.tope_transferencia, c.actualizado_en,
                   l.minimo, l.maximo_diario, l.maximo_transferencia, l.multiplo,
                   s.id AS s_id, s.tope_diario AS s_tope_diario, s.tope_transferencia AS s_tope_transferencia,
                   s.registrada_en AS s_registrada_en, s.rige_desde AS s_rige_desde
            FROM configuracion_topes c
            JOIN limites_segmento l ON l.segmento = c.segmento
            LEFT JOIN solicitud_cambio_tope s ON s.cliente_id = c.cliente_id AND s.estado = 'PROGRAMADA'
            WHERE c.cliente_id = :clienteId
            """;

    private final DatabaseClient db;

    public TopesRepositorio(DatabaseClient db) {
        this.db = db;
    }

    /** Lectura sin bloqueo, para GET. */
    public Mono<EstadoTopesCliente> buscarEstado(String clienteId) {
        return db.sql(SELECT_ESTADO)
                .bind("clienteId", clienteId)
                .map(TopesRepositorio::aEstado)
                .one();
    }

    /**
     * Bloquea la fila del cliente hasta el fin de la transacción y luego lee su estado.
     * Serializa las solicitudes concurrentes del mismo cliente sin afectar a los demás.
     *
     * <p>Son dos sentencias a propósito: en READ COMMITTED, un {@code SELECT ... JOIN ... FOR UPDATE}
     * que espera el bloqueo revalida solo la fila bloqueada y devuelve la solicitud programada
     * de la foto anterior a la espera. Leer después de obtener el bloqueo usa una foto nueva.
     */
    public Mono<EstadoTopesCliente> buscarEstadoParaActualizar(String clienteId) {
        return db.sql("SELECT cliente_id FROM configuracion_topes WHERE cliente_id = :clienteId FOR UPDATE")
                .bind("clienteId", clienteId)
                .map(fila -> fila.get(0, String.class))
                .one()
                .flatMap(this::buscarEstado);
    }

    public Mono<Void> actualizarTopes(String clienteId, long topeDiario, long topeTransferencia, Instant ahora) {
        return db.sql("""
                        UPDATE configuracion_topes
                        SET tope_diario = :diario, tope_transferencia = :transferencia, actualizado_en = :ahora
                        WHERE cliente_id = :clienteId
                        """)
                .bind("diario", topeDiario)
                .bind("transferencia", topeTransferencia)
                .bind("ahora", utc(ahora))
                .bind("clienteId", clienteId)
                .then();
    }

    public Mono<Void> cambiarEstado(UUID solicitudId, EstadoSolicitud estado) {
        return db.sql("UPDATE solicitud_cambio_tope SET estado = :estado WHERE id = :id")
                .bind("estado", estado.name())
                .bind("id", solicitudId)
                .then();
    }

    public Mono<SolicitudCambioTope> insertarSolicitud(SolicitudCambioTope s) {
        return db.sql("""
                        INSERT INTO solicitud_cambio_tope
                            (id, cliente_id, tope_diario, tope_transferencia, estado, registrada_en, rige_desde)
                        VALUES (:id, :clienteId, :diario, :transferencia, :estado, :registradaEn, :rigeDesde)
                        """)
                .bind("id", s.id())
                .bind("clienteId", s.clienteId())
                .bind("diario", s.topeDiario())
                .bind("transferencia", s.topeTransferencia())
                .bind("estado", s.estado().name())
                .bind("registradaEn", utc(s.registradaEn()))
                .bind("rigeDesde", utc(s.rigeDesde()))
                .then()
                .thenReturn(s);
    }

    private static EstadoTopesCliente aEstado(Readable fila) {
        var configuracion = new ConfiguracionTopes(
                fila.get("cliente_id", String.class),
                fila.get("segmento", String.class),
                fila.get("cuenta_ultimos4", String.class),
                fila.get("celular_ultimos2", String.class),
                fila.get("tope_diario", Long.class),
                fila.get("tope_transferencia", Long.class),
                instante(fila, "actualizado_en"));
        var limites = new Limites(
                fila.get("minimo", Long.class),
                fila.get("maximo_diario", Long.class),
                fila.get("maximo_transferencia", Long.class),
                fila.get("multiplo", Long.class));
        UUID idProgramada = fila.get("s_id", UUID.class);
        SolicitudCambioTope programada = idProgramada == null ? null : new SolicitudCambioTope(
                idProgramada,
                configuracion.clienteId(),
                fila.get("s_tope_diario", Long.class),
                fila.get("s_tope_transferencia", Long.class),
                EstadoSolicitud.PROGRAMADA,
                instante(fila, "s_registrada_en"),
                instante(fila, "s_rige_desde"));
        return new EstadoTopesCliente(configuracion, limites, programada);
    }

    private static Instant instante(Readable fila, String columna) {
        OffsetDateTime valor = fila.get(columna, OffsetDateTime.class);
        return valor == null ? null : valor.toInstant();
    }

    static OffsetDateTime utc(Instant instante) {
        return instante.atOffset(ZoneOffset.UTC);
    }
}
