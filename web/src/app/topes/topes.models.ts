/** Contrato de GET /api/v1/topes y POST /api/v1/topes/solicitudes (sección 4.2). */

export type Campo = 'topeDiario' | 'topePorTransferencia';

export interface Topes {
  topeDiario: number;
  topePorTransferencia: number;
}

export interface Limites {
  minimo: number;
  maximoDiario: number;
  maximoPorTransferencia: number;
  multiplo: number;
}

export interface CambioProgramado extends Topes {
  id: string;
  rigeDesde: string;
}

export interface TopesCliente {
  segmento: string;
  /** Ya viene enmascarada desde el servidor, p. ej. "Ahorros ••••0935". */
  cuenta: string;
  /** Ya viene enmascarado desde el servidor, p. ej. "••• ••• ••03". */
  celularNotificaciones: string;
  vigentes: Topes;
  cambioProgramado: CambioProgramado | null;
  limites: Limites;
}

export type EstadoSolicitud = 'APLICADA' | 'PROGRAMADA';

export interface SolicitudRegistrada extends Topes {
  id: string;
  estado: EstadoSolicitud;
  registradaEn: string;
  rigeDesde: string;
}

export interface ErrorCampoApi {
  campo: Campo;
  codigo: string;
}

export interface ErrorApi {
  codigo: string;
  mensaje: string;
  campos: ErrorCampoApi[];
}
