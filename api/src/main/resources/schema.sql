-- Límites que fija la Gerencia de Riesgo por segmento. Viven en la base de datos
-- para que un ajuste rija el mismo día sin publicar una nueva versión del cliente.
CREATE TABLE IF NOT EXISTS limites_segmento (
    segmento              VARCHAR(20) PRIMARY KEY,
    minimo                BIGINT      NOT NULL CHECK (minimo > 0),
    maximo_diario         BIGINT      NOT NULL CHECK (maximo_diario >= minimo),
    maximo_transferencia  BIGINT      NOT NULL CHECK (maximo_transferencia >= minimo),
    multiplo              BIGINT      NOT NULL CHECK (multiplo > 0),
    actualizado_en        TIMESTAMPTZ NOT NULL
);

-- Entidad ConfiguracionTopes. La cuenta y el celular se guardan solo con sus
-- últimos dígitos: el dato completo nunca llega a esta capa.
CREATE TABLE IF NOT EXISTS configuracion_topes (
    cliente_id          VARCHAR(40) PRIMARY KEY,
    segmento            VARCHAR(20) NOT NULL REFERENCES limites_segmento (segmento),
    cuenta_ultimos4     CHAR(4)     NOT NULL,
    celular_ultimos2    CHAR(2)     NOT NULL,
    tope_diario         BIGINT      NOT NULL CHECK (tope_diario > 0),
    tope_transferencia  BIGINT      NOT NULL CHECK (tope_transferencia > 0),
    actualizado_en      TIMESTAMPTZ NOT NULL
);

-- Entidad SolicitudCambioTope. Las fechas se guardan en UTC (TIMESTAMPTZ).
CREATE TABLE IF NOT EXISTS solicitud_cambio_tope (
    id                  UUID        PRIMARY KEY,
    cliente_id          VARCHAR(40) NOT NULL REFERENCES configuracion_topes (cliente_id),
    tope_diario         BIGINT      NOT NULL CHECK (tope_diario > 0),
    tope_transferencia  BIGINT      NOT NULL CHECK (tope_transferencia > 0),
    estado              VARCHAR(12) NOT NULL CHECK (estado IN ('APLICADA', 'PROGRAMADA', 'CANCELADA')),
    registrada_en       TIMESTAMPTZ NOT NULL,
    rige_desde          TIMESTAMPTZ NOT NULL
);

-- Un cliente tiene como máximo un cambio programado: lo garantiza la base de datos,
-- no solo el código, para que dos peticiones concurrentes no lo violen.
CREATE UNIQUE INDEX IF NOT EXISTS ux_solicitud_una_programada
    ON solicitud_cambio_tope (cliente_id) WHERE estado = 'PROGRAMADA';

CREATE INDEX IF NOT EXISTS ix_solicitud_cliente_registro
    ON solicitud_cambio_tope (cliente_id, registrada_en DESC);

-- Topes que rigen en este momento, calculados al leer. Es el contrato para el
-- servicio de transferencias: no depende de ningún job que "aplique" cambios.
CREATE OR REPLACE VIEW topes_vigentes AS
SELECT c.cliente_id,
       CASE WHEN s.rige_desde <= now() THEN s.tope_diario        ELSE c.tope_diario        END AS tope_diario,
       CASE WHEN s.rige_desde <= now() THEN s.tope_transferencia ELSE c.tope_transferencia END AS tope_transferencia
FROM configuracion_topes c
LEFT JOIN solicitud_cambio_tope s
       ON s.cliente_id = c.cliente_id AND s.estado = 'PROGRAMADA';
