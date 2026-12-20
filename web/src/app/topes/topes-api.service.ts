import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, catchError, throwError, timeout } from 'rxjs';

import { ErrorApi, SolicitudRegistrada, Topes, TopesCliente } from './topes.models';

/** Tiempo máximo de espera por respuesta: mejor un error claro que una pantalla colgada. */
export const TIEMPO_MAXIMO_MS = 10_000;

/**
 * Cliente HTTP del servicio de topes.
 *
 * No guarda nada en localStorage, sessionStorage ni cachés propias: si la API falla, la
 * pantalla muestra el error y no datos viejos como si estuvieran vigentes (ver INCIDENTE.md).
 * No envía X-Cliente-Id: la identidad la pone la puerta de enlace (en local, el proxy).
 */
@Injectable({ providedIn: 'root' })
export class TopesApiService {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/v1/topes';

  obtener(): Observable<TopesCliente> {
    return this.http.get<TopesCliente>(this.base).pipe(timeout(TIEMPO_MAXIMO_MS), catchError(normalizarError));
  }

  solicitar(topes: Topes): Observable<SolicitudRegistrada> {
    return this.http
      .post<SolicitudRegistrada>(`${this.base}/solicitudes`, topes)
      .pipe(timeout(TIEMPO_MAXIMO_MS), catchError(normalizarError));
  }
}

/** Convierte cualquier fallo en el cuerpo del contrato para que la pantalla lo trate igual. */
function normalizarError(error: unknown): Observable<never> {
  if (error instanceof HttpErrorResponse && esErrorApi(error.error)) {
    return throwError(() => error.error as ErrorApi);
  }
  const sinRespuesta: ErrorApi = {
    codigo: 'SIN_SERVICIO',
    mensaje: 'No pudimos comunicarnos con el servicio de topes. Intenta de nuevo en unos minutos.',
    campos: [],
  };
  return throwError(() => sinRespuesta);
}

function esErrorApi(cuerpo: unknown): cuerpo is ErrorApi {
  return typeof cuerpo === 'object' && cuerpo !== null && typeof (cuerpo as ErrorApi).codigo === 'string';
}
