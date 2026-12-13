import { gatewayOrigin } from './android-local';
import { Injectable, inject } from '@angular/core';
import { Session } from './session';

export interface RunInput {
  performedAt: string;
  distanceMeters: number;
  elapsedSeconds: number;
  movingSeconds: number | null;
}

export interface Run extends RunInput {
  runId: string;
  revision: number;
  elapsedPaceSecondsPerKm: number;
  movingPaceSecondsPerKm: number | null;
}

export interface ExerciseSet {
  repetitions: number | null;
  weight: number | null;
  weightUnit: 'kg' | 'lb';
  weightMode: 'TOTAL' | 'PER_DUMBBELL';
  rpe: number | null;
}

export interface CatalogInput {
  name: string;
  variant: string;
  equipment: string;
  aliases: string[];
}

export interface CatalogExercise extends CatalogInput {
  exerciseId: string;
}

export interface Exercise {
  exerciseId?: string | null;
  exerciseName: string;
  sets: ExerciseSet[];
}

export interface DraftCorrection {
  exerciseNumber: number;
  setNumber: number | null;
  exerciseName: string | null;
  exerciseId: string | null;
  repetitions: number | null;
  weight: number | null;
  weightUnit: ExerciseSet['weightUnit'] | null;
}

export interface Preview {
  correction?: DraftCorrection | null;
  ambiguousExercises?: number[];
  exercises: Exercise[];
  issues: { line: number; message: string }[];
}

export interface Summary {
  workoutId: string;
  performedAt: string;
}

export interface Workout extends Summary {
  revision: number;
  exercises: Exercise[];
}

export interface HistoryPage {
  items: Summary[];
  nextCursor: string | null;
}

export class WorkoutError extends Error {
  constructor(
    readonly status: number,
    readonly code?: string,
  ) {
    super('Petición rechazada');
  }
}

@Injectable({ providedIn: 'root' })
export class Workouts {
  private readonly session = inject(Session);
  private readonly url = gatewayOrigin + '/api/v1/workouts';

  private readonly pendingWrites = new Set<Promise<unknown>>();

  private async trackWrite<T>(write: Promise<T>) {
    this.pendingWrites.add(write);
    try {
      return await write;
    } finally {
      this.pendingWrites.delete(write);
    }
  }

  create(performedAt: string, exercises: Exercise[]) {
    return this.trackWrite(this.request<Workout>('', JSON.stringify({ performedAt, exercises })));
  }

  update(workout: Workout, performedAt: string, exercises: Exercise[]) {
    return this.trackWrite(
      this.request<Workout>(
        this.versionedPath(workout),
        JSON.stringify({ performedAt, exercises }),
        'PUT',
      ),
    );
  }

  async remove(workout: Workout) {
    await this.trackWrite(this.send(this.versionedPath(workout), undefined, 'DELETE'));
  }

  private versionedPath(workout: Workout) {
    return '/' + encodeURIComponent(workout.workoutId) + '?revision=' + workout.revision;
  }

  searchCatalog(query: string) {
    return this.request<CatalogExercise[]>('/catalog?q=' + encodeURIComponent(query));
  }

  addToCatalog(input: CatalogInput) {
    return this.request<CatalogExercise>('/catalog', JSON.stringify(input));
  }

  preview(text: string) {
    return this.request<Preview>('/preview', JSON.stringify({ text }));
  }

  async list(cursor?: string) {
    await Promise.allSettled(this.pendingWrites);
    return this.request<HistoryPage>(cursor ? '?cursor=' + encodeURIComponent(cursor) : '');
  }

  async detail(id: string) {
    await Promise.allSettled(this.pendingWrites);
    return this.request<Workout>('/' + encodeURIComponent(id));
  }

  async runs(cursor?: string) {
    await Promise.allSettled(this.pendingWrites);
    return this.request<{ items: Run[]; nextCursor: string | null }>(
      '/runs' + (cursor ? '?cursor=' + encodeURIComponent(cursor) : ''),
    );
  }

  async run(id: string) {
    await Promise.allSettled(this.pendingWrites);
    return this.request<Run>('/runs/' + encodeURIComponent(id));
  }

  saveRun(input: RunInput, original?: Run) {
    const path = original ? this.runPath(original) : '/runs';
    return this.trackWrite(
      this.request<Run>(path, JSON.stringify(input), original ? 'PUT' : 'POST'),
    );
  }

  removeRun(run: Run) {
    return this.trackWrite(this.send(this.runPath(run), undefined, 'DELETE'));
  }

  private runPath(run: Run) {
    return '/runs/' + encodeURIComponent(run.runId) + '?revision=' + run.revision;
  }

  private async request<T>(path: string, body?: string, method?: string): Promise<T> {
    const response = await this.send(path, body, method);
    return response.json();
  }

  private async send(path: string, body?: string, method = body ? 'POST' : 'GET') {
    const headers = new Headers({ Authorization: 'Bearer ' + (await this.session.accessToken()) });
    if (body) headers.set('Content-Type', 'application/json');
    const response = await fetch(this.url + path, {
      method,
      body,
      headers,
      cache: 'no-store',
      redirect: 'error',
      signal: AbortSignal.timeout(15000),
    });
    if (response.status === 401) this.session.signedIn.set(false);
    if (!response.ok) {
      const problem = await response.json().catch(() => null);
      throw new WorkoutError(response.status, problem?.code);
    }
    return response;
  }
}
