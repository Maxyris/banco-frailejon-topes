package co.frailejon.topes;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.testcontainers.containers.PostgreSQLContainer;

import co.frailejon.topes.config.DatosIniciales;

/**
 * Base de las pruebas de integración: PostgreSQL real en un contenedor (el mismo motor que
 * en ejecución), reloj controlable y datos del enunciado recargados antes de cada prueba.
 */
@SpringBootTest(
        classes = {TopesApplication.class, PruebaIntegracion.Config.class},
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "topes.datos-iniciales.cargar=false")
@AutoConfigureWebTestClient
public abstract class PruebaIntegracion {

    /** Momento fijo de "arranque" para las pruebas: 18 de diciembre de 2026, 10:00 en Colombia. */
    protected static final Instant ARRANQUE = OffsetDateTime.parse("2026-12-18T10:00:00-05:00").toInstant();

    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    static {
        POSTGRES.start();
    }

    @Autowired
    protected WebTestClient web;

    @Autowired
    protected RelojDePrueba reloj;

    @Autowired
    protected DatosIniciales datos;

    @BeforeEach
    void reiniciarEstado() {
        reloj.fijar(ARRANQUE);
        datos.cargar().block(Duration.ofSeconds(10));
    }

    @Configuration(proxyBeanMethods = false)
    static class Config {
        @Bean
        @Primary
        RelojDePrueba relojDePrueba() {
            return new RelojDePrueba(ARRANQUE);
        }
    }
}
