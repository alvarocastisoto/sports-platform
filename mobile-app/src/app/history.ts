import { DatePipe } from '@angular/common';
import { Component, inject, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { IonContent, IonIcon } from '@ionic/angular';
import { addOutline, arrowBackOutline } from 'ionicons/icons';
import { SessionList } from './session-list';
import { Summary, Workout, Workouts } from './workouts';

@Component({
  imports: [IonContent, IonIcon, RouterLink, SessionList],
  template: `
    <ion-content>
      <section class="page">
        <p class="eyebrow">Diario de fuerza</p>
        <h1>Historial</h1>
        <div class="split">
          <div class="panel">
            @if (items().length) {
              <h2>Entrenamientos</h2>
              <app-session-list [items]="items()" [history]="true" />
            }
            @if (failed()) {
              <p role="alert">No se pudo consultar el historial.</p>
              <button class="quiet" (click)="load()">Reintentar</button>
            } @else if (busy()) {
              <p role="status">Cargando sesiones…</p>
            } @else if (cursor) {
              <button class="quiet" (click)="load()">Ver más</button>
            } @else if (!items().length) {
              <h2>Aún no has registrado entrenamientos.</h2>
              <p>Cuando guardes una sesión, aparecerá aquí con la fecha y la hora local.</p>
              <a class="action" routerLink="/entrenar">Registrar el primero</a>
            }
          </div>
          @if (items().length) {
            <aside class="panel">
              <h2>¿Has entrenado hoy?</h2>
              <p>Añade tus series a mano o escribe una línea por ejercicio.</p>
              <a class="action" routerLink="/entrenar"
                ><ion-icon [icon]="add" aria-hidden="true" />Nuevo entrenamiento</a
              >
            </aside>
          }
        </div>
      </section>
    </ion-content>
  `,
})
export class History {
  private readonly workouts = inject(Workouts);
  private request = 0;
  protected readonly add = addOutline;
  protected readonly items = signal<Summary[]>([]);
  protected cursor: string | null = null;
  protected readonly busy = signal(false);
  protected readonly failed = signal(false);

  ionViewWillEnter() {
    this.items.set([]);
    this.cursor = null;
    this.busy.set(false);
    return this.load();
  }

  protected async load() {
    if (this.busy()) return;
    const request = ++this.request;
    this.busy.set(true);
    this.failed.set(false);
    try {
      const page = await this.workouts.list(this.cursor ?? undefined);
      if (request !== this.request) return;
      this.items.update((items) => [...items, ...page.items]);
      this.cursor = page.nextCursor;
    } catch {
      if (request === this.request) this.failed.set(true);
    } finally {
      if (request === this.request) this.busy.set(false);
    }
  }
}

@Component({
  imports: [DatePipe, IonContent, IonIcon, RouterLink],
  template: ` <ion-content>
    <section class="page">
      <a class="link" routerLink="/historial"
        ><ion-icon [icon]="back" aria-hidden="true" />Volver al historial</a
      >
      @if (workout(); as session) {
        <h1>Entrenamiento</h1>
        <div class="split">
          <aside class="panel">
            <p class="eyebrow">Sesión registrada</p>
            <h2>{{ session.performedAt | date: 'dd/MM/yyyy · HH:mm' }}</h2>
            <a class="link" routerLink="/entrenar"
              ><ion-icon [icon]="add" aria-hidden="true" />Nuevo entrenamiento</a
            >
          </aside>
          <div class="stack">
            @for (exercise of session.exercises; track $index) {
              <article class="panel">
                <p class="eyebrow">Ejercicio {{ $index + 1 }}</p>
                <h2>{{ exercise.exerciseName }}</h2>
                @for (set of exercise.sets; track $index) {
                  <div class="row">
                    <span
                      >Serie {{ $index + 1 }} · {{ set.repetitions }} × {{ set.weight }}
                      {{ set.weightUnit }}
                      {{ set.weightMode === 'TOTAL' ? 'en total' : 'por mancuerna' }}</span
                    >
                    @if (set.rpe != null) {
                      <small>RPE {{ set.rpe }}</small>
                    }
                  </div>
                }
              </article>
            }
          </div>
        </div>
      } @else if (failed()) {
        <p role="alert">Esta sesión no está disponible.</p>
        <button class="quiet" (click)="ionViewWillEnter()">Reintentar</button>
      } @else {
        <p role="status">Cargando sesión…</p>
      }
    </section>
  </ion-content>`,
  styles: `
    h2 {
      margin-block: 0.5rem 1rem;
    }
    .row {
      border-top: 1px solid var(--border);
      padding: 0.9rem 0;
      font-weight: 600;
    }
    small {
      padding: 0.25rem 0.55rem;
      border-radius: 0.45rem;
      color: var(--accent);
      background: var(--selected);
    }
    @media (min-width: 56rem) {
      aside {
        grid-area: 1/2;
      }
    }
  `,
})
export class Detail {
  private readonly route = inject(ActivatedRoute);
  private readonly workouts = inject(Workouts);
  private request = 0;
  protected readonly add = addOutline;
  protected readonly back = arrowBackOutline;
  protected readonly workout = signal<Workout | null>(null);
  protected readonly failed = signal(false);

  async ionViewWillEnter() {
    const request = ++this.request;
    this.failed.set(false);
    this.workout.set(null);
    try {
      const workout = await this.workouts.detail(this.route.snapshot.params['id']);
      if (request === this.request) this.workout.set(workout);
    } catch {
      if (request === this.request) this.failed.set(true);
    }
  }
}
