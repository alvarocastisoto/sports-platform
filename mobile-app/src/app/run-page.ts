import { DatePipe } from '@angular/common';
import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { IonContent } from '@ionic/angular';
import { SportSwitch } from './sport-switch';
import { Run, WorkoutError, Workouts } from './workouts';
import { duration, localDate, meters, pace, seconds } from './run-units';

@Component({
  imports: [DatePipe, FormsModule, IonContent, RouterLink, SportSwitch],
  templateUrl: './run-page.html',
  styleUrl: './training.scss',
  styles: `
    .link.danger {
      color: var(--danger);
    }
    strong {
      font-size: 1.35rem;
      letter-spacing: -0.035em;
    }
    .row + .row {
      border-top: 1px solid var(--border);
    }
  `,
})
export class RunPage {
  private readonly workouts = inject(Workouts);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private request = 0;
  protected readonly duration = duration;
  protected readonly pace = pace;
  protected readonly run = signal<Run | undefined>(undefined);
  protected readonly editing = signal(false);
  protected readonly confirming = signal(false);
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly id: string | null = this.route.snapshot.paramMap.get('id');
  protected date = localDate(new Date());
  protected kilometers = '';
  protected elapsed = '';
  protected moving = '';

  ionViewWillLeave() {
    this.request++;
  }

  async ionViewWillEnter() {
    this.error.set('');
    this.confirming.set(false);
    this.busy.set(false);
    this.editing.set(!this.id);
    if (!this.id) return;
    this.run.set(undefined);
    const request = ++this.request;
    try {
      const run = await this.workouts.run(this.id);
      if (request === this.request) this.run.set(run);
    } catch {
      if (request === this.request) this.error.set('Esta carrera no está disponible.');
    }
  }

  protected edit(run: Run) {
    this.date = localDate(new Date(run.performedAt));
    this.kilometers = String(run.distanceMeters / 1000).replace('.', ',');
    this.elapsed = duration(run.elapsedSeconds);
    this.moving = run.movingSeconds == null ? '' : duration(run.movingSeconds);
    this.editing.set(true);
  }

  protected async save() {
    if (this.busy()) return;
    const distanceMeters = meters(this.kilometers);
    const elapsedSeconds = seconds(this.elapsed);
    const movingSeconds = seconds(this.moving);
    const date = new Date(this.date);
    const local = this.date.length === 16 ? this.date + ':00' : this.date;
    if (!Number.isFinite(date.getTime()) || localDate(date) !== local) {
      this.error.set('Revisa la fecha y la hora local de inicio.');
      return;
    }
    if (!distanceMeters) {
      this.error.set('Indica una distancia positiva en km con hasta tres decimales.');
      return;
    }
    if (!elapsedSeconds || (this.moving.trim() && !movingSeconds)) {
      this.error.set('Indica tiempos positivos en formato mm:ss o h:mm:ss.');
      return;
    }
    if (movingSeconds && movingSeconds > elapsedSeconds) {
      this.error.set('El tiempo en movimiento no puede superar la duración total.');
      return;
    }
    const original = this.run();
    const performedAt =
      original && local === localDate(new Date(original.performedAt))
        ? original.performedAt
        : date.toISOString();
    await this.write(async () => {
      const saved = await this.workouts.saveRun(
        { performedAt, distanceMeters, elapsedSeconds, movingSeconds },
        original,
      );
      return () => {
        if (original) {
          this.run.set(saved);
          this.editing.set(false);
        } else {
          this.date = localDate(new Date());
          this.kilometers = this.elapsed = this.moving = '';
          void this.router.navigate(['/historial/carrera', saved.runId]);
        }
      };
    });
  }

  protected async remove(run: Run) {
    if (!this.confirming() || this.busy()) return;
    await this.write(async () => {
      await this.workouts.removeRun(run);
      return () => void this.router.navigate(['/historial/carrera'], { replaceUrl: true });
    });
  }

  private async write(operation: () => Promise<() => void>) {
    const request = ++this.request;
    this.busy.set(true);
    this.error.set('');
    try {
      const finish = await operation();
      if (request === this.request) finish();
    } catch (error) {
      if (request !== this.request) return;
      this.error.set(
        error instanceof WorkoutError && error.status === 409
          ? 'La carrera ha cambiado. Recárgala antes de continuar.'
          : 'No se pudo confirmar la operación. Comprueba el historial antes de repetirla.',
      );
    } finally {
      if (request === this.request) this.busy.set(false);
    }
  }
}
