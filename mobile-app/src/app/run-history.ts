import { DatePipe } from '@angular/common';
import { Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { IonContent } from '@ionic/angular';
import { SportSwitch } from './sport-switch';
import { Run, WorkoutError, Workouts } from './workouts';
import { pace } from './run-units';

@Component({
  imports: [DatePipe, IonContent, RouterLink, SportSwitch],
  template: `
    <ion-content>
      <section class="page">
        <p class="eyebrow">Diario deportivo</p>
        <h1>Historial</h1>
        <app-sport-switch base="/historial" [running]="true" />
        <div class="split">
          <div class="panel">
            <h2>Carreras</h2>
            @for (run of items(); track run.runId) {
              <a class="row" [routerLink]="['/historial/carrera', run.runId]">
                <time [attr.datetime]="run.performedAt">
                  {{ run.performedAt | date: 'dd/MM/yyyy · HH:mm' }}
                </time>
                <span
                  >{{ run.distanceMeters / 1000 }} km ·
                  {{ pace(run.elapsedPaceSecondsPerKm) }}</span
                >
              </a>
            }
            @if (failed()) {
              <p role="alert">No se pudieron cargar las carreras.</p>
              <button class="quiet" (click)="load()">Reintentar</button>
            } @else if (busy()) {
              <p role="status">Cargando carreras…</p>
            } @else if (cursor) {
              <button class="quiet" (click)="load()">Ver más</button>
            } @else if (!items().length) {
              <p>Aún no has registrado carreras.</p>
            }
          </div>
          <aside class="panel">
            <h2>¿Has salido a correr?</h2>
            <p>Guarda la distancia y la duración para consultar tu ritmo medio.</p>
            <a class="action" routerLink="/entrenar/carrera">Registrar carrera</a>
          </aside>
        </div>
      </section>
    </ion-content>
  `,
  styles: `
    a.row {
      padding-block: 1rem;
      border-bottom: 1px solid var(--border);
    }
    time {
      color: var(--ion-text-color);
    }
  `,
})
export class RunHistory {
  private readonly workouts = inject(Workouts);
  private request = 0;
  protected readonly pace = pace;
  protected readonly items = signal<Run[]>([]);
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
      const page = await this.workouts.runs(this.cursor ?? undefined);
      if (request !== this.request) return;
      this.items.update((items) => [...items, ...page.items]);
      this.cursor = page.nextCursor;
    } catch (error) {
      if (request !== this.request) return;
      // Another device may have deleted the run anchoring this page.
      if (this.cursor && error instanceof WorkoutError && error.status === 400) {
        this.items.set([]);
        this.cursor = null;
      }
      this.failed.set(true);
    } finally {
      if (request === this.request) this.busy.set(false);
    }
  }
}
