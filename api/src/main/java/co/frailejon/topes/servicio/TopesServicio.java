package co.frailejon.topes.servicio;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.reactive.TransactionalOperator;

import co.frailejon.topes.dominio.ErrorNegocio;
import co.frailejon.topes.dominio.EstadoSolicitud;
import co.frailejon.topes.dominio.Topes;
import co.frailejon.topes.dominio.ValidadorTopes;
import co.frailejon.topes.persistencia.EstadoTopesCliente;
import co.frailejon.topes.persistencia.SolicitudCambioTope;
import co.frailejon.topes.persistencia.TopesRepositorio;
import reactor.core.publisher.Mono;

/**
 * Casos de uso: consultar los topes que rigen y registrar una solicitud de cambio.
 *
 * <p>Un aumento rige 24 horas después de registrado; una reducción rige de inmediato. Si una
 * solicitud sube cualquiera de los dos topes, toda la solicitud es un aumento. Una nueva
 * solicitud reemplaza el cambio programado pendiente (queda CANCELADO).
 *
 * <p>No hay job que aplique los cambios programados: lo vigente se calcula al leer comparando
 * rigeDesde con el reloj, y un cambio vencido se consolida en la siguiente escritura del
 * mismo cliente, dentro de su transacción.
 */
@Service
public class TopesServicio {

    static final Duration ESPERA_AUMENTO = Duration.ofHours(24);
    private static final Logger log = LoggerFactory.getLogger(TopesServicio.class);

    private final TopesRepositorio repositorio;
    private final TransactionalOperator tx;
    private final Clock reloj;

    public TopesServicio(TopesRepositorio repositorio, TransactionalOperator tx, Clock reloj) {
        this.repositorio = repositorio;
        this.tx = tx;
        this.reloj = reloj;
    }

    public Mono<VistaTopes> consultar(String clienteId) {
        return repositorio.buscarEstado(clienteId)
                .switchIfEmpty(Mono.error(ErrorNegocio::clienteNoEncontrado))
                .map(estado -> vista(estado, reloj.instant()));
    }

    public Mono<SolicitudCambioTope> solicitar(String clienteId, Topes solicitados) {
        return Mono.defer(() -> {
                    Instant ahora = reloj.instant().truncatedTo(ChronoUnit.SECONDS);
                    return repositorio.buscarEstadoParaActualizar(clienteId)
                            .switchIfEmpty(Mono.error(ErrorNegocio::clienteNoEncontrado))
                            .flatMap(estado -> registrar(estado, solicitados, ahora));
                })
                .as(tx::transactional)
                .doOnSuccess(s -> log.info("Solicitud {} registrada cliente={}", s.estado(), enmascararId(clienteId)));
    }

    private Mono<SolicitudCambioTope> registrar(EstadoTopesCliente estado, Topes solicitados, Instant ahora) {
        String clienteId = estado.configuracion().clienteId();
        Topes vigentes = estado.configuracion().topes();
        SolicitudCambioTope pendiente = estado.programada();
        Mono<Void> consolidar = Mono.empty();

        if (pendiente != null && pendiente.rigeEn(ahora)) {
            vigentes = pendiente.topes();
            consolidar = repositorio.actualizarTopes(clienteId, vigentes.diario(), vigentes.porTransferencia(), ahora)
                    .then(repositorio.cambiarEstado(pendiente.id(), EstadoSolicitud.APLICADA));
            pendiente = null;
        }

        var error = ValidadorTopes.validar(solicitados, vigentes, estado.limites());
        if (error.isPresent()) {
            return Mono.error(error.get());
        }

        Mono<Void> cancelarPendiente = pendiente == null
                ? Mono.empty()
                : repositorio.cambiarEstado(pendiente.id(), EstadoSolicitud.CANCELADA);

        boolean aumento = solicitados.esAumentoRespectoDe(vigentes);
        var nueva = new SolicitudCambioTope(
                UUID.randomUUID(),
                clienteId,
                solicitados.diario(),
                solicitados.porTransferencia(),
                aumento ? EstadoSolicitud.PROGRAMADA : EstadoSolicitud.APLICADA,
                ahora,
                aumento ? ahora.plus(ESPERA_AUMENTO) : ahora);
        Mono<Void> aplicar = aumento
                ? Mono.empty()
                : repositorio.actualizarTopes(clienteId, solicitados.diario(), solicitados.porTransferencia(), ahora);

        return consolidar
                .then(cancelarPendiente)
                .then(aplicar)
                .then(repositorio.insertarSolicitud(nueva));
    }

    static VistaTopes vista(EstadoTopesCliente estado, Instant ahora) {
        var config = estado.configuracion();
        var programada = estado.programada();
        boolean yaRige = programada != null && programada.rigeEn(ahora);
        return new VistaTopes(
                config.segmento(),
                config.cuentaUltimos4(),
                config.celularUltimos2(),
                yaRige ? programada.topes() : config.topes(),
                yaRige ? null : programada,
                estado.limites());
    }

    /** El identificador opaco tampoco se registra completo. */
    static String enmascararId(String clienteId) {
        if (clienteId == null || clienteId.length() <= 4) {
            return "••••";
        }
        return clienteId.substring(0, 2) + "••••" + clienteId.substring(clienteId.length() - 2);
    }
}
