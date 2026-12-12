import { DatePipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { IonContent, IonIcon } from '@ionic/angular';
import { addOutline, arrowForwardOutline, statsChartOutline, trophyOutline } from 'ionicons/icons';
import { SessionList } from './session-list';
import { Summary, Workout, Workouts } from './workouts';

@Component({
  imports: [DatePipe, IonContent, IonIcon, RouterLink, SessionList],
  templateUrl: './home.html',
  styles: `
    .cover {
      background-position:
        right -2rem center,
        center;
      background-size:
        49% auto,
        cover;
      background-repeat: no-repeat;
    }
    .cover h2 {
      max-width: 65%;
      font-size: clamp(1.7rem, 6vw, 2.7rem);
      margin-block: 0.65rem 1.5rem;
      line-height: 1.06;
    }
    .cover .action {
      margin-top: 1rem;
    }
    .metrics {
      display: flex;
      gap: 1.5rem;
      margin-block: 1.25rem;
    }
    .metrics span {
      color: var(--muted);
      font-size: 0.875rem;
    }
    strong {
      display: block;
      color: var(--ion-text-color);
      font-size: 2rem;
      letter-spacing: -0.04em;
    }
    @media (max-width: 32rem) {
      .cover {
        background-position:
          right -1.5rem top,
          center;
      }
      .cover .action {
        width: 100%;
      }
    }
  `,
})
export class Home {
  private readonly workouts = inject(Workouts);
  private request = 0;
  protected readonly add = addOutline;
  protected readonly arrow = arrowForwardOutline;
  protected readonly recent = signal<Summary[]>([]);
  protected readonly latest = signal<Workout | null>(null);
  protected readonly sets = computed(() =>
    this.latest()?.exercises.reduce((total, exercise) => total + exercise.sets.length, 0),
  );
  protected readonly busy = signal(true);
  protected readonly failed = signal(false);

  async ionViewWillEnter() {
    const request = ++this.request;
    this.recent.set([]);
    this.latest.set(null);
    this.busy.set(true);
    this.failed.set(false);
    try {
      const { items } = await this.workouts.list();
      if (request !== this.request) return;
      this.recent.set(items.slice(0, 4));
      if (items.length) {
        const session = await this.workouts.detail(items[0].workoutId);
        if (request === this.request) this.latest.set(session);
      }
    } catch {
      if (request === this.request) this.failed.set(true);
    } finally {
      if (request === this.request) this.busy.set(false);
    }
  }
}

@Component({
  imports: [IonContent, IonIcon, RouterLink],
  template: ` <ion-content>
    <section class="page">
      <p class="eyebrow">Diario de fuerza</p>
      <h1>Progreso</h1>
      <div class="split">
        <div class="panel">
          <h2>Compara tus sesiones</h2>
          <p>Consulta las cargas, repeticiones y el esfuerzo de cada serie en el historial.</p>
          <a class="action" routerLink="/historial"
            >Abrir historial <ion-icon [icon]="arrow" aria-hidden="true"
          /></a>
        </div>
        <div class="panel">
          <h2>Próximamente</h2>
          <p>Las estadísticas todavía no están disponibles.</p>
          <div><ion-icon [icon]="chart" aria-hidden="true" />Evolución de cargas</div>
          <div><ion-icon [icon]="trophy" aria-hidden="true" />Récords personales</div>
        </div>
      </div>
    </section>
  </ion-content>`,
  styles: `
    .panel div {
      display: flex;
      align-items: center;
      gap: 1rem;
      padding-block: 1rem;
      border-top: 1px solid var(--border);
      font-weight: 650;
    }
    ion-icon {
      color: var(--accent);
    }
    .action ion-icon {
      color: inherit;
    }
  `,
})
export class Progress {
  protected readonly arrow = arrowForwardOutline;
  protected readonly chart = statsChartOutline;
  protected readonly trophy = trophyOutline;
}
