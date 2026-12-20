package co.frailejon.topes.config;

import java.time.Clock;
import java.time.ZoneId;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RelojConfig {

    /** Zona en la que se muestran las fechas; se guardan siempre en UTC. */
    public static final ZoneId ZONA_COLOMBIA = ZoneId.of("America/Bogota");

    /** Reloj inyectable: las pruebas lo reemplazan para simular el paso de las 24 horas. */
    @Bean
    public Clock reloj() {
        return Clock.systemUTC();
    }
}
