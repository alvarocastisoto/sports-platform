import { Component, computed, inject, signal, viewChildren } from '@angular/core';
import { FormsModule, NgForm } from '@angular/forms';
import { Router } from '@angular/router';
import { createOutline, chevronDownOutline, addOutline } from 'ionicons/icons';
import { IonContent, IonIcon } from '@ionic/angular';
import { ExercisePicker } from './exercise-picker';
import { Exercise, ExerciseSet, Preview, Workouts } from './workouts';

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
  imports: [FormsModule, IonContent, IonIcon, ExercisePicker],
  styleUrl: './training.scss',
  templateUrl: './training.html',
})
export class Training {
  private readonly workouts = inject(Workouts);
  private readonly router = inject(Router);
  protected readonly edit = createOutline;
  protected readonly down = chevronDownOutline;
  protected readonly add = addOutline;
  protected exercises = [newExercise()];
  protected date = localTime();
  protected readonly saving = signal(false);
  protected readonly failed = signal(false);
  protected text = '';
  protected readonly parsing = signal(false);
  private readonly pickers = viewChildren(ExercisePicker);
  protected readonly busy = computed(
    () => this.saving() || this.parsing() || this.pickers().some((picker) => picker.adding()),
  );
  protected readonly issues = signal<Preview['issues']>([]);
  protected readonly reviewing = signal(false);

  protected async preview() {
    if (this.busy() || !this.text.trim()) return;
    this.parsing.set(true);
    this.issues.set([]);
    try {
      const result = await this.workouts.preview(this.text);
      if (result.issues.length) {
        this.issues.set(result.issues);
        return;
      }
      const first = this.exercises[0];
      const set = first.sets[0];
      const empty =
        this.exercises.length === 1 &&
        !first.exerciseName &&
        first.sets.length === 1 &&
        set.repetitions == null &&
        set.weight == null &&
        set.rpe == null &&
        set.weightMode === 'TOTAL' &&
        set.weightUnit === 'kg';
      const combined = empty ? result.exercises : [...this.exercises, ...result.exercises];
      if (combined.length > 100 || !result.exercises.length) {
        this.issues.set([
          { line: 0, message: 'La sesión debe contener entre 1 y 100 ejercicios.' },
        ]);
        return;
      }
      this.exercises = combined;
      this.text = '';
      this.reviewing.set(true);
    } catch {
      this.issues.set([
        { line: 0, message: 'No se pudo preparar la vista previa. Vuelve a intentarlo.' },
      ]);
    } finally {
      this.parsing.set(false);
    }
  }

  protected addExercise() {
    this.exercises.push(newExercise());
  }

  protected addSet(exercise: Exercise) {
    exercise.sets.push(newSet());
  }

  protected async save(form: NgForm) {
    if (this.busy() || this.text.trim() || form.invalid || !this.date) return;
    this.saving.set(true);
    this.failed.set(false);
    try {
      const saved = await this.workouts.create(new Date(this.date).toISOString(), this.exercises);
      this.exercises = [newExercise()];
      this.reviewing.set(false);
      this.issues.set([]);
      this.date = localTime();
      await this.router.navigate(['/historial', saved.workoutId]);
    } catch {
      this.failed.set(true);
    } finally {
      this.saving.set(false);
    }
  }
}
