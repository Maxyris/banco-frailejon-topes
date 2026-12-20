import { Component, ElementRef, computed, inject, input, linkedSignal, output, signal, viewChild } from '@angular/core';

import { pesos } from './formato';
import { CodigoError, mensajeDeCampo, mensajeGeneral, validarSolicitud } from './reglas-topes';
import { TopesApiService } from './topes-api.service';
import { Campo, ErrorApi, SolicitudRegistrada, TopesCliente } from './topes.models';

const formatoMiles = new Intl.NumberFormat('es-CO', { maximumFractionDigits: 0 });

/**
 * Formulario "Cambiar topes". Valida en el cliente con las mismas reglas que el servidor y,
 * si el servidor responde con errores, los muestra junto a cada campo con los mismos textos.
 */
@Component({
  selector: 'app-cambiar-topes-form',
  templateUrl: './cambiar-topes-form.html',
  styleUrl: './cambiar-topes-form.css',
})
export class CambiarTopesForm {
  private readonly api = inject(TopesApiService);

  readonly topes = input.required<TopesCliente>();
  readonly registrada = output<SolicitudRegistrada>();

  private readonly inputDiario = viewChild.required<ElementRef<HTMLInputElement>>('inputDiario');
  private readonly inputTransferencia = viewChild.required<ElementRef<HTMLInputElement>>('inputTransferencia');
  private readonly alertaGeneral = viewChild<ElementRef<HTMLElement>>('alertaGeneral');

  /** Se reinician con los topes vigentes cada vez que la pantalla se actualiza. */
  readonly textoDiario = linkedSignal(() => formatoMiles.format(this.topes().vigentes.topeDiario));
  readonly textoTransferencia = linkedSignal(() => formatoMiles.format(this.topes().vigentes.topePorTransferencia));

  private readonly tocado = signal<Record<Campo, boolean>>({ topeDiario: false, topePorTransferencia: false });
  private readonly intentoEnviar = signal(false);
  private readonly erroresServidor = signal<Partial<Record<Campo, string>>>({});
  private readonly errorServidorGeneral = signal<string | null>(null);
  readonly enviando = signal(false);

  private readonly validacion = computed(() =>
    validarSolicitud(this.textoDiario(), this.textoTransferencia(), this.topes().vigentes, this.topes().limites),
  );

  readonly ayudaDiario = computed(() => this.ayuda(this.topes().limites.maximoDiario));
  readonly ayudaTransferencia = computed(() => this.ayuda(this.topes().limites.maximoPorTransferencia));
  readonly errorDiario = computed(() => this.errorDe('topeDiario'));
  readonly errorTransferencia = computed(() => this.errorDe('topePorTransferencia'));
  readonly errorGeneral = computed(() => {
    if (this.errorServidorGeneral()) return this.errorServidorGeneral();
    const general = this.validacion().general;
    return this.intentoEnviar() && general ? mensajeGeneral(general) : null;
  });

  cambiar(campo: Campo, evento: Event): void {
    const valor = (evento.target as HTMLInputElement).value;
    (campo === 'topeDiario' ? this.textoDiario : this.textoTransferencia).set(valor);
    this.erroresServidor.update(({ [campo]: _, ...resto }) => resto);
    this.errorServidorGeneral.set(null);
  }

  salir(campo: Campo): void {
    this.tocado.update((t) => ({ ...t, [campo]: true }));
  }

  enviar(evento: Event): void {
    evento.preventDefault();
    if (this.enviando()) return;
    this.intentoEnviar.set(true);
    this.errorServidorGeneral.set(null);

    const { valores } = this.validacion();
    if (!valores) {
      // Diferido: Firefox devuelve el foco al botón si se mueve dentro del mismo evento submit.
      setTimeout(() => this.enfocarPrimerError());
      return;
    }

    this.enviando.set(true);
    this.api.solicitar(valores).subscribe({
      next: (solicitud) => {
        this.enviando.set(false);
        this.intentoEnviar.set(false);
        this.tocado.set({ topeDiario: false, topePorTransferencia: false });
        this.registrada.emit(solicitud);
      },
      error: (error: ErrorApi) => {
        this.enviando.set(false);
        this.mostrarErrorServidor(error);
      },
    });
  }

  private mostrarErrorServidor(error: ErrorApi): void {
    const limites = this.topes().limites;
    const porCampo: Partial<Record<Campo, string>> = {};
    for (const { campo, codigo } of error.campos ?? []) {
      porCampo[campo] = mensajeDeCampo(codigo, campo, limites) ?? error.mensaje;
    }
    this.erroresServidor.set(porCampo);
    this.errorServidorGeneral.set(
      error.campos?.length ? null : (mensajeGeneral(error.codigo) ?? error.mensaje),
    );
    setTimeout(() => this.enfocarPrimerError());
  }

  private errorDe(campo: Campo): string | null {
    const delServidor = this.erroresServidor()[campo];
    if (delServidor) return delServidor;
    const codigo: CodigoError | undefined = this.validacion().campos[campo];
    // El error entre campos aparece en cuanto se toca cualquiera de los dos: bajar el diario
    // por debajo del de transferencia invalida el otro campo.
    const tocado =
      this.intentoEnviar() ||
      this.tocado()[campo] ||
      (codigo === 'TRANSFERENCIA_SUPERA_DIARIO' && this.tocado().topeDiario);
    if (!tocado) return null;
    return codigo ? mensajeDeCampo(codigo, campo, this.topes().limites) : null;
  }

  private enfocarPrimerError(): void {
    if (this.errorDiario()) {
      this.inputDiario().nativeElement.focus();
    } else if (this.errorTransferencia()) {
      this.inputTransferencia().nativeElement.focus();
    } else {
      this.alertaGeneral()?.nativeElement.focus();
    }
  }

  private ayuda(maximo: number): string {
    const l = this.topes().limites;
    return `Entre ${pesos(l.minimo)} y ${pesos(maximo)}, en múltiplos de ${pesos(l.multiplo)}.`;
  }
}
