import { Component, ElementRef, Injector, OnInit, afterNextRender, inject, signal, viewChild } from '@angular/core';

import { CambiarTopesForm } from './cambiar-topes-form';
import { fechaColombia, pesos } from './formato';
import { TopesApiService } from './topes-api.service';
import { ErrorApi, SolicitudRegistrada, TopesCliente } from './topes.models';

type Estado = 'cargando' | 'listo' | 'error';

/**
 * Pantalla "Mis topes": cuenta y celular enmascarados, topes vigentes, cambio programado,
 * límites del segmento y el formulario para cambiarlos. Los datos viven solo en memoria.
 */
@Component({
  selector: 'app-mis-topes',
  imports: [CambiarTopesForm],
  templateUrl: './mis-topes.html',
  styleUrl: './mis-topes.css',
})
export class MisTopes implements OnInit {
  private readonly api = inject(TopesApiService);
  private readonly injector = inject(Injector);

  readonly estado = signal<Estado>('cargando');
  readonly datos = signal<TopesCliente | null>(null);
  readonly mensajeError = signal('');
  readonly actualizando = signal(false);
  readonly resultado = signal<SolicitudRegistrada | null>(null);

  private readonly avisoResultado = viewChild<ElementRef<HTMLElement>>('avisoResultado');

  protected readonly pesos = pesos;
  protected readonly fecha = fechaColombia;

  ngOnInit(): void {
    this.cargar();
  }

  cargar(): void {
    if (this.datos()) {
      this.actualizando.set(true);
    } else {
      this.estado.set('cargando');
    }
    this.api.obtener().subscribe({
      next: (datos) => {
        this.datos.set(datos);
        this.estado.set('listo');
        this.actualizando.set(false);
      },
      error: (error: ErrorApi) => {
        // Si la API falla no se muestran datos anteriores como vigentes: se borra lo que había.
        this.datos.set(null);
        this.mensajeError.set(error.mensaje);
        this.estado.set('error');
        this.actualizando.set(false);
      },
    });
  }

  alRegistrar(solicitud: SolicitudRegistrada): void {
    this.resultado.set(solicitud);
    this.cargar();
    // Tras dibujar el aviso: así el lector de pantalla lo lee y la vista se desplaza hasta él.
    afterNextRender(() => this.avisoResultado()?.nativeElement.focus(), { injector: this.injector });
  }
}
