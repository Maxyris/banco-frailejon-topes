import { Campo, Limites, Topes } from './topes.models';
import { pesos } from './formato';

/**
 * Las mismas reglas del servidor (ValidadorTopes y LectorSolicitud), en el mismo orden y con
 * los mismos códigos, usando los límites que entrega GET. Nada de límites fijos en el cliente:
 * si Riesgo los ajusta, el formulario valida con los nuevos sin publicar otra versión.
 *
 * Orden: forma (REQUERIDO, ENTERO_POSITIVO) → por campo FUERA_DE_LIMITES y luego
 * MULTIPLO_INVALIDO → TRANSFERENCIA_SUPERA_DIARIO → SIN_CAMBIOS.
 */
export type CodigoError =
  | 'REQUERIDO'
  | 'ENTERO_POSITIVO'
  | 'FUERA_DE_LIMITES'
  | 'MULTIPLO_INVALIDO'
  | 'TRANSFERENCIA_SUPERA_DIARIO'
  | 'SIN_CAMBIOS';

export interface ResultadoValidacion {
  campos: Partial<Record<Campo, CodigoError>>;
  /** Error que no pertenece a un campo (SIN_CAMBIOS). */
  general: CodigoError | null;
  /** Valores listos para enviar, solo si no hay errores. */
  valores: Topes | null;
}

const ETIQUETAS: Record<Campo, string> = {
  topeDiario: 'tope diario',
  topePorTransferencia: 'tope por transferencia',
};

/**
 * Convierte lo que escribió el cliente en pesos enteros. Acepta separadores de miles
 * ("2.000.000", "2 000 000", "$2.000.000"); rechaza decimales con coma, signos y letras.
 */
export function leerMonto(texto: string): number | 'REQUERIDO' | 'ENTERO_POSITIVO' {
  const limpio = texto.trim().replace(/^\$\s*/, '').replace(/[.\s]/g, '');
  if (limpio === '') {
    return 'REQUERIDO';
  }
  if (!/^\d+$/.test(limpio)) {
    return 'ENTERO_POSITIVO';
  }
  const valor = Number(limpio);
  if (!Number.isSafeInteger(valor) || valor <= 0) {
    return 'ENTERO_POSITIVO';
  }
  return valor;
}

export function validarSolicitud(
  textoDiario: string,
  textoTransferencia: string,
  vigentes: Topes,
  limites: Limites,
): ResultadoValidacion {
  const diario = leerMonto(textoDiario);
  const transferencia = leerMonto(textoTransferencia);
  const campos: Partial<Record<Campo, CodigoError>> = {};

  if (typeof diario !== 'number') campos.topeDiario = diario;
  if (typeof transferencia !== 'number') campos.topePorTransferencia = transferencia;
  if (typeof diario !== 'number' || typeof transferencia !== 'number') {
    return { campos, general: null, valores: null };
  }

  const errorDiario = errorDeCampo(diario, limites.maximoDiario, limites);
  const errorTransferencia = errorDeCampo(transferencia, limites.maximoPorTransferencia, limites);
  if (errorDiario) campos.topeDiario = errorDiario;
  if (errorTransferencia) campos.topePorTransferencia = errorTransferencia;
  if (errorDiario || errorTransferencia) {
    return { campos, general: null, valores: null };
  }

  if (transferencia > diario) {
    return { campos: { topePorTransferencia: 'TRANSFERENCIA_SUPERA_DIARIO' }, general: null, valores: null };
  }
  if (diario === vigentes.topeDiario && transferencia === vigentes.topePorTransferencia) {
    return { campos: {}, general: 'SIN_CAMBIOS', valores: null };
  }
  return { campos: {}, general: null, valores: { topeDiario: diario, topePorTransferencia: transferencia } };
}

function errorDeCampo(valor: number, maximo: number, limites: Limites): CodigoError | null {
  if (valor < limites.minimo || valor > maximo) return 'FUERA_DE_LIMITES';
  if (valor % limites.multiplo !== 0) return 'MULTIPLO_INVALIDO';
  return null;
}

/** Un aumento sube al menos uno de los dos topes; rige 24 horas después. */
export function esAumento(solicitados: Topes, vigentes: Topes): boolean {
  return (
    solicitados.topeDiario > vigentes.topeDiario ||
    solicitados.topePorTransferencia > vigentes.topePorTransferencia
  );
}

/**
 * Mensaje para un código, sea del cliente o del servidor: los dos usan los mismos textos.
 * Devuelve null si el código no es conocido (se mostrará el mensaje del servidor).
 */
export function mensajeDeCampo(codigo: string, campo: Campo, limites: Limites): string | null {
  const etiqueta = ETIQUETAS[campo];
  const maximo = campo === 'topeDiario' ? limites.maximoDiario : limites.maximoPorTransferencia;
  switch (codigo) {
    case 'REQUERIDO':
      return `Ingresa el ${etiqueta}.`;
    case 'ENTERO_POSITIVO':
      return `Ingresa el ${etiqueta} en pesos, solo con números y sin decimales.`;
    case 'FUERA_DE_LIMITES':
      return `El ${etiqueta} debe estar entre ${pesos(limites.minimo)} y ${pesos(maximo)}.`;
    case 'MULTIPLO_INVALIDO':
      return `El ${etiqueta} debe ser múltiplo de ${pesos(limites.multiplo)}.`;
    case 'TRANSFERENCIA_SUPERA_DIARIO':
      return 'El tope por transferencia no puede ser mayor que el tope diario.';
    default:
      return null;
  }
}

export function mensajeGeneral(codigo: string): string | null {
  return codigo === 'SIN_CAMBIOS' ? 'Los valores son iguales a tus topes vigentes. Cambia al menos uno.' : null;
}
