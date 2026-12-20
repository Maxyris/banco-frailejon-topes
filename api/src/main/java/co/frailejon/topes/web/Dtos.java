package co.frailejon.topes.web;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import co.frailejon.topes.config.RelojConfig;
import co.frailejon.topes.dominio.ErrorCampo;
import co.frailejon.topes.dominio.EstadoSolicitud;
import co.frailejon.topes.dominio.Limites;
import co.frailejon.topes.dominio.Topes;
import co.frailejon.topes.persistencia.SolicitudCambioTope;
import co.frailejon.topes.servicio.VistaTopes;

/** Contrato JSON de la sección 4.2. Las fechas salen en hora de Colombia con su zona. */
final class Dtos {

    private Dtos() {
    }

    record TopesRespuesta(
            String segmento,
            String cuenta,
            String celularNotificaciones,
            TopesDto vigentes,
            CambioProgramadoDto cambioProgramado,
            LimitesDto limites) {

        static TopesRespuesta de(VistaTopes v) {
            return new TopesRespuesta(
                    v.segmento(),
                    Enmascarador.cuenta(v.cuentaUltimos4()),
                    Enmascarador.celular(v.celularUltimos2()),
                    TopesDto.de(v.vigentes()),
                    v.cambioProgramado() == null ? null : CambioProgramadoDto.de(v.cambioProgramado()),
                    LimitesDto.de(v.limites()));
        }
    }

    record TopesDto(long topeDiario, long topePorTransferencia) {
        static TopesDto de(Topes t) {
            return new TopesDto(t.diario(), t.porTransferencia());
        }
    }

    record CambioProgramadoDto(UUID id, long topeDiario, long topePorTransferencia, OffsetDateTime rigeDesde) {
        static CambioProgramadoDto de(SolicitudCambioTope s) {
            return new CambioProgramadoDto(s.id(), s.topeDiario(), s.topeTransferencia(), colombia(s.rigeDesde()));
        }
    }

    record LimitesDto(long minimo, long maximoDiario, long maximoPorTransferencia, long multiplo) {
        static LimitesDto de(Limites l) {
            return new LimitesDto(l.minimo(), l.maximoDiario(), l.maximoPorTransferencia(), l.multiplo());
        }
    }

    record SolicitudRespuesta(
            UUID id,
            EstadoSolicitud estado,
            long topeDiario,
            long topePorTransferencia,
            OffsetDateTime registradaEn,
            OffsetDateTime rigeDesde) {

        static SolicitudRespuesta de(SolicitudCambioTope s) {
            return new SolicitudRespuesta(s.id(), s.estado(), s.topeDiario(), s.topeTransferencia(),
                    colombia(s.registradaEn()), colombia(s.rigeDesde()));
        }
    }

    record ErrorRespuesta(String codigo, String mensaje, List<ErrorCampo> campos) {
    }

    static OffsetDateTime colombia(Instant instante) {
        return instante.atZone(RelojConfig.ZONA_COLOMBIA).toOffsetDateTime();
    }
}
