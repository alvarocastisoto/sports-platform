import { Component, inject, input, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { NavigationStart, Router } from '@angular/router';
import { IonIcon } from '@ionic/angular';
import { micOutline, stopCircleOutline } from 'ionicons/icons';
import { installSpanish, listen, speechError } from './workout-speech';
import { dictatedText } from './dictated-text';

@Component({
  selector: 'app-dictation',
  imports: [IonIcon],
  host: {
    '(document:visibilitychange)': 'visibilityChanged()',
    '(window:pagehide)': 'cancel()',
    '(document:keydown.escape)': 'cancel()',
  },
  template: `
    <button
      type="button"
      class="mic"
      [class.listening]="listening()"
      [disabled]="!active() && (disabled() || installing())"
      (click)="toggle()"
    >
      <ion-icon [icon]="active() ? stop : mic" aria-hidden="true" />
      {{ active() ? 'Cancelar dictado' : 'Dictar entrenamiento' }}
    </button>
    <p role="status">{{ message() }}</p>
    @if (downloadable()) {
      <button
        type="button"
        class="quiet"
        [disabled]="installing() || disabled()"
        (click)="install()"
      >
        Instalar español en el navegador
      </button>
    }
  `,
  styles: `
    :host {
      display: block;
    }
    button {
      width: 100%;
    }
    p {
      margin: 0.55rem 0 0;
      font-size: 0.9rem;
    }
    .quiet {
      margin-top: 0.75rem;
    }
    .mic.listening {
      background: var(--ink);
      color: var(--lime);
    }
    @media (prefers-reduced-motion: no-preference) {
      .mic {
        transition:
          background-color 0.2s,
          color 0.2s;
      }
      .listening ion-icon {
        animation: pulse 1s ease-in-out infinite alternate;
      }
      @keyframes pulse {
        to {
          transform: scale(1.2);
          opacity: 0.7;
        }
      }
    }
  `,
})
export class Dictation {
  readonly disabled = input(false);
  readonly transcript = output<string>();
  readonly active = signal(false);
  protected readonly mic = micOutline;
  protected readonly stop = stopCircleOutline;
  protected readonly listening = signal(false);
  protected readonly downloadable = signal(false);
  protected readonly installing = signal(false);
  protected readonly message = signal('Dictado local en español. La app no guarda audio.');
  private session?: AbortController;

  constructor() {
    // Ionic conserva las páginas al navegar.
    inject(Router)
      .events.pipe(takeUntilDestroyed())
      .subscribe((event) => {
        if (event instanceof NavigationStart) this.cancel();
      });
  }

  protected async install() {
    this.installing.set(true);
    this.message.set('Instalando español…');
    try {
      if (await installSpanish()) {
        this.downloadable.set(false);
        this.message.set('Español instalado. Ya puedes dictar.');
        return;
      }
    } catch {
      // La descarga puede estar bloqueada por el navegador.
    } finally {
      this.installing.set(false);
    }
    this.message.set('No se pudo instalar español. Puedes escribir el entrenamiento.');
  }

  protected async toggle() {
    if (this.active()) return this.cancel();
    const session = new AbortController();
    this.session = session;
    this.active.set(true);
    this.downloadable.set(false);
    this.message.set('Preparando el micrófono…');
    try {
      const text = await listen(session.signal, () => {
        if (this.session !== session) return;
        this.listening.set(true);
        this.message.set('Escuchando… Habla y haz una pausa al terminar.');
      });
      if (this.session !== session) return;
      if (!text.trim()) throw new Error('no-speech');
      this.transcript.emit(dictatedText(text.trim()));
      this.message.set(
        'Revisa el texto y la modalidad de carga antes de preparar la vista previa.',
      );
    } catch (error) {
      if (this.session !== session) return;
      if (error instanceof Error && error.message === 'downloadable') {
        this.downloadable.set(true);
        this.message.set('El dictado local requiere descargar el idioma. También puedes escribir.');
      } else {
        this.message.set(speechError(error));
      }
    } finally {
      if (this.session === session) this.reset();
    }
  }

  private reset() {
    this.session = undefined;
    this.active.set(false);
    this.listening.set(false);
  }

  protected cancel() {
    if (!this.session) return;
    this.session.abort();
    this.reset();
    this.message.set('Dictado cancelado.');
  }

  protected visibilityChanged() {
    if (document.hidden) this.cancel();
  }

  ngOnDestroy() {
    this.cancel();
  }
}
