/** Formato de montos y fechas. Las fechas llegan en ISO 8601 y se muestran en hora de Colombia. */

const PESOS = new Intl.NumberFormat('es-CO', {
  style: 'currency',
  currency: 'COP',
  maximumFractionDigits: 0,
  minimumFractionDigits: 0,
});

const FECHA_COLOMBIA = new Intl.DateTimeFormat('es-CO', {
  timeZone: 'America/Bogota',
  day: 'numeric',
  month: 'long',
  year: 'numeric',
  hour: 'numeric',
  minute: '2-digit',
  hour12: true,
});

/** 2000000 → "$ 2.000.000" (el espacio depende del navegador; se normaliza a uno sin ruptura). */
export function pesos(valor: number): string {
  return PESOS.format(valor).replace(/\s/g, '\u00a0');
}

/** "2026-12-19T09:10:00-05:00" → "19 de diciembre de 2026, 9:10 a. m." en hora de Colombia. */
export function fechaColombia(iso: string): string {
  return FECHA_COLOMBIA.format(new Date(iso));
}
