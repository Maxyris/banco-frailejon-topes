import { describe, expect, it } from 'vitest';

import { esAumento, leerMonto, mensajeDeCampo, validarSolicitud } from './reglas-topes';
import { Limites, Topes } from './topes.models';

const CLASICO: Limites = { minimo: 100_000, maximoDiario: 5_000_000, maximoPorTransferencia: 2_000_000, multiplo: 10_000 };
const VIGENTES: Topes = { topeDiario: 3_000_000, topePorTransferencia: 1_000_000 };

const validar = (d: string, t: string) => validarSolicitud(d, t, VIGENTES, CLASICO);

describe('leerMonto', () => {
  it('acepta enteros con o sin separadores de miles', () => {
    expect(leerMonto('2000000')).toBe(2_000_000);
    expect(leerMonto('2.000.000')).toBe(2_000_000);
    expect(leerMonto('$ 2.000.000')).toBe(2_000_000);
    expect(leerMonto(' 2 000 000 ')).toBe(2_000_000);
  });

  it('REQUERIDO si está vacío', () => {
    expect(leerMonto('')).toBe('REQUERIDO');
    expect(leerMonto('   ')).toBe('REQUERIDO');
  });

  it.each(['2000000,5', '-2000000', '0', 'dos millones', '1e6', '99999999999999999999'])(
    'ENTERO_POSITIVO para "%s"',
    (texto) => expect(leerMonto(texto)).toBe('ENTERO_POSITIVO'),
  );
});

describe('validarSolicitud: las mismas reglas y el mismo orden que el servidor', () => {
  it('sin errores devuelve los valores a enviar', () => {
    expect(validar('2.000.000', '800.000')).toEqual({
      campos: {},
      general: null,
      valores: { topeDiario: 2_000_000, topePorTransferencia: 800_000 },
    });
  });

  it('los extremos del segmento son válidos', () => {
    expect(validar('5000000', '2000000').valores).not.toBeNull();
    expect(validar('100000', '100000').valores).not.toBeNull();
  });

  it('400: REQUERIDO y ENTERO_POSITIVO se revisan antes que los límites', () => {
    expect(validar('', '9999999999').campos).toEqual({ topeDiario: 'REQUERIDO' });
    expect(validar('abc', '').campos).toEqual({ topeDiario: 'ENTERO_POSITIVO', topePorTransferencia: 'REQUERIDO' });
  });

  it.each([
    ['90000', '90000', 'topeDiario'],
    ['5010000', '1000000', 'topeDiario'],
    ['3000000', '2010000', 'topePorTransferencia'],
    ['3000000', '90000', 'topePorTransferencia'],
  ])('FUERA_DE_LIMITES: %s / %s en %s', (d, t, campo) => {
    expect(validar(d, t).campos).toMatchObject({ [campo]: 'FUERA_DE_LIMITES' });
  });

  it('MULTIPLO_INVALIDO cuando no es múltiplo de 10.000', () => {
    expect(validar('3005000', '1000000').campos).toEqual({ topeDiario: 'MULTIPLO_INVALIDO' });
  });

  it('reporta el error de cada campo cuando ambos fallan', () => {
    expect(validar('3005000', '9000000').campos).toEqual({
      topeDiario: 'MULTIPLO_INVALIDO',
      topePorTransferencia: 'FUERA_DE_LIMITES',
    });
  });

  it('TRANSFERENCIA_SUPERA_DIARIO solo si ambos campos son válidos', () => {
    expect(validar('1000000', '1500000').campos).toEqual({ topePorTransferencia: 'TRANSFERENCIA_SUPERA_DIARIO' });
    expect(validar('1500000', '1500000').valores).not.toBeNull();
  });

  it('SIN_CAMBIOS si los dos son iguales a los vigentes', () => {
    expect(validar('3.000.000', '1.000.000')).toEqual({ campos: {}, general: 'SIN_CAMBIOS', valores: null });
  });

  it('usa los límites recibidos: un ajuste de Riesgo cambia la validación sin publicar el cliente', () => {
    const ajustado = { ...CLASICO, maximoDiario: 6_000_000 };
    expect(validarSolicitud('6000000', '1000000', VIGENTES, ajustado).valores).not.toBeNull();
  });
});

describe('esAumento', () => {
  it('es aumento si sube cualquiera de los dos, aunque el otro baje', () => {
    expect(esAumento({ topeDiario: 4_000_000, topePorTransferencia: 500_000 }, VIGENTES)).toBe(true);
    expect(esAumento({ topeDiario: 2_000_000, topePorTransferencia: 500_000 }, VIGENTES)).toBe(false);
  });
});

describe('mensajeDeCampo', () => {
  it('incluye los límites del segmento en el mensaje', () => {
    expect(mensajeDeCampo('FUERA_DE_LIMITES', 'topeDiario', CLASICO)).toMatch(/100\.000.*5\.000\.000/);
    expect(mensajeDeCampo('FUERA_DE_LIMITES', 'topePorTransferencia', CLASICO)).toMatch(/2\.000\.000/);
    expect(mensajeDeCampo('MULTIPLO_INVALIDO', 'topeDiario', CLASICO)).toMatch(/10\.000/);
  });

  it('devuelve null para un código desconocido', () => {
    expect(mensajeDeCampo('OTRO', 'topeDiario', CLASICO)).toBeNull();
  });
});
