import { DatePipe } from '@angular/common';
import { Component, inject, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { IonContent } from '@ionic/angular';
import { Summary, Workout, Workouts } from './workouts';

@Component({
  imports: [DatePipe, IonContent, RouterLink],
  template: ` <ion-content>
    <section class="page">
      <p class="eyebrow">FUERZA</p>
      <h1>Historial</h1>
      @if (failed()) {
        <p role="alert">No se pudo consultar el historial.</p>
        <button (click)="load()">Reintentar</button>
      }
      @for (item of items(); track item.workoutId) {
        <a class="entry row" [routerLink]="['/historial', item.workoutId]">
          {{ item.performedAt | date: 'dd/MM/yyyy · HH:mm' }} <span>Ver sesión →</span>
        </a>
      } @empty {
        @if (!busy() && !failed()) {
          <p>Aún no has registrado entrenamientos.</p>
          <a class="action" routerLink="/entrenar">Registrar el primero</a>
        }
      }
      @if (busy()) {
        <p role="status">Cargando sesiones…</p>
      } @else if (cursor && !failed()) {
        <button (click)="load()">Ver más</button>
      }
    </section>
  </ion-content>`,
})
export class History {
  private readonly workouts = inject(Workouts);
  protected readonly items = signal<Summary[]>([]);
  protected cursor: string | null = null;
  protected readonly busy = signal(false);
  protected readonly failed = signal(false);

  ionViewWillEnter() {
    this.items.set([]);
    this.cursor = null;
    void this.load();
  }

  protected async load() {
    if (this.busy()) return;
    this.busy.set(true);
    this.failed.set(false);
    try {
      const page = await this.workouts.list(this.cursor ?? undefined);
      this.items.update((items) => [...items, ...page.items]);
      this.cursor = page.nextCursor;
    } catch {
      this.failed.set(true);
    } finally {
      this.busy.set(false);
    }
  }
}

@Component({
  imports: [DatePipe, IonContent, RouterLink],
  template: ` <ion-content>
    <section class="page">
      <a routerLink="/historial">← Historial</a>
      @if (workout(); as session) {
        <h1>Entrenamiento</h1>
        <p>{{ session.performedAt | date: 'dd/MM/yyyy · HH:mm' }}</p>
        @for (exercise of session.exercises; track $index) {
          <article>
            <h2>{{ exercise.exerciseName }}</h2>
            @for (set of exercise.sets; track $index) {
              <p>
                Serie {{ $index + 1 }} · {{ set.repetitions }} × {{ set.weight }}
                {{ set.weightUnit }}
                {{ set.weightMode === 'TOTAL' ? 'en total' : 'por mancuerna' }}
                @if (set.rpe != null) {
                  · RPE {{ set.rpe }}
                }
              </p>
            }
          </article>
        }
      } @else if (failed()) {
        <p role="alert">Esta sesión no está disponible.</p>
      } @else {
        <p role="status">Cargando sesión…</p>
      }
    </section>
  </ion-content>`,
})
export class Detail {
  private readonly route = inject(ActivatedRoute);
  private readonly workouts = inject(Workouts);
  protected readonly workout = signal<Workout | null>(null);
  protected readonly failed = signal(false);

  async ionViewWillEnter() {
    this.failed.set(false);
    this.workout.set(null);
    try {
      this.workout.set(await this.workouts.detail(this.route.snapshot.params['id']));
    } catch {
      this.failed.set(true);
    }
  }
}
