import { Component, inject, signal } from '@angular/core';
import { FormsModule, NgForm } from '@angular/forms';
import { Router } from '@angular/router';
import { IonContent } from '@ionic/angular';
import { Exercise, ExerciseSet, Workouts } from './workouts';

function newSet(): ExerciseSet {
  return { repetitions: null, weight: null, weightUnit: 'kg', weightMode: 'TOTAL', rpe: null };
}

function newExercise(): Exercise {
  return { exerciseName: '', sets: [newSet()] };
}

function localTime() {
  const now = new Date();
  return new Date(now.getTime() - now.getTimezoneOffset() * 60000).toISOString().slice(0, 16);
}

@Component({
  imports: [FormsModule, IonContent],
  templateUrl: './training.html',
})
export class Training {
  private readonly workouts = inject(Workouts);
  private readonly router = inject(Router);
  protected exercises = [newExercise()];
  protected date = localTime();
  protected readonly saving = signal(false);
  protected readonly failed = signal(false);

  protected addExercise() {
    this.exercises.push(newExercise());
  }

  protected addSet(exercise: Exercise) {
    exercise.sets.push(newSet());
  }

  protected async save(form: NgForm) {
    if (this.saving() || form.invalid || !this.date) return;
    this.saving.set(true);
    this.failed.set(false);
    try {
      const saved = await this.workouts.create(new Date(this.date).toISOString(), this.exercises);
      this.exercises = [newExercise()];
      this.date = localTime();
      await this.router.navigate(['/historial', saved.workoutId]);
    } catch {
      this.failed.set(true);
    } finally {
      this.saving.set(false);
    }
  }
}
