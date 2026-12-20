package co.frailejon.topes;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

/** Reloj controlable para simular el paso del tiempo (las 24 horas de un aumento). */
public class RelojDePrueba extends Clock {

    private volatile Instant ahora;

    public RelojDePrueba(Instant inicio) {
        this.ahora = inicio;
    }

    public void fijar(Instant instante) {
        this.ahora = instante;
    }

    public void avanzar(Duration duracion) {
        this.ahora = ahora.plus(duracion);
    }

    @Override
    public ZoneId getZone() {
        return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return this;
    }

    @Override
    public Instant instant() {
        return ahora;
    }
}
