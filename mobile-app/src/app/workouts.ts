import { Injectable, inject } from '@angular/core';
import { Session } from './session';

export interface ExerciseSet {
  repetitions: number | null;
  weight: number | null;
  weightUnit: 'kg' | 'lb';
  weightMode: 'TOTAL' | 'PER_DUMBBELL';
  rpe: number | null;
}

export interface Exercise {
  exerciseName: string;
  sets: ExerciseSet[];
}

export interface Summary {
  workoutId: string;
  performedAt: string;
}

export interface Workout extends Summary {
  exercises: Exercise[];
}

export interface HistoryPage {
  items: Summary[];
  nextCursor: string | null;
}

@Injectable({ providedIn: 'root' })
export class Workouts {
  private readonly session = inject(Session);
  private readonly url = 'http://localhost:8080/api/v1/workouts';

  create(performedAt: string, exercises: Exercise[]) {
    return this.request<Workout>('', JSON.stringify({ performedAt, exercises }));
  }

  list(cursor?: string) {
    return this.request<HistoryPage>(cursor ? '?cursor=' + encodeURIComponent(cursor) : '');
  }

  detail(id: string) {
    return this.request<Workout>('/' + encodeURIComponent(id));
  }

  private async request<T>(path: string, body?: string): Promise<T> {
    const headers = new Headers({ Authorization: 'Bearer ' + (await this.session.accessToken()) });
    if (body) headers.set('Content-Type', 'application/json');
    const response = await fetch(this.url + path, {
      method: body ? 'POST' : 'GET',
      body,
      headers,
      cache: 'no-store',
      redirect: 'error',
      signal: AbortSignal.timeout(15000),
    });
    if (response.status === 401) this.session.signedIn.set(false);
    if (!response.ok) throw new Error('Petición rechazada');
    return response.json();
  }
}
