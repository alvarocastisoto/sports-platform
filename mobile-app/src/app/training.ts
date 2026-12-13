import { Component, computed, inject, input, output, signal, viewChildren } from '@angular/core';
import { FormsModule, NgForm } from '@angular/forms';
import { Router } from '@angular/router';
import { createOutline, chevronDownOutline, addOutline } from 'ionicons/icons';
import { IonContent, IonIcon } from '@ionic/angular';
import { ExercisePicker } from './exercise-picker';
import { Exercise, ExerciseSet, Preview, Workout, WorkoutError, Workouts } from './workouts';

function newSet(): ExerciseSet {
  return { repetitions: null, weight: null, weightUnit: 'kg', weightMode: 'TOTAL', rpe: null };
}

function newExercise(): Exercise {
  return { exerciseName: '', sets: [newSet()] };
}

function localTime(now = new Date()) {
  return new Date(now.getTime() - now.getTimezoneOffset() * 60000).toISOString().slice(0, 16);
}

@Component({
  selector: 'app-workout-form',
  imports: [FormsModule, IonIcon, ExercisePicker],
  styleUrl: './training.scss',
  templateUrl: './training.html',
})
export class WorkoutForm {
  readonly original = input<Workout>();
  readonly saved = output<Workout>();
  readonly cancel = output<void>();
  readonly reload = output<void>();
  protected readonly conflict = signal(false);
  protected readonly error = signal('');

  ngOnInit() {
    const original = this.original();
    if (original) {
      this.exercises = structuredClone(original.exercises);
      this.date = localTime(new Date(original.performedAt));
    }
  }

  private readonly workouts = inject(Workouts);
  protected readonly edit = createOutline;
  protected readonly down = chevronDownOutline;
  protected readonly add = addOutline;
  protected exercises = [newExercise()];
  protected date = localTime();
  protected readonly saving = signal(false);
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
    if (this.busy() || this.conflict() || this.text.trim() || form.invalid || !this.date) return;
    this.saving.set(true);
    this.error.set('');
    const original = this.original();
    try {
      // Conservar el instante exacto si no se ha cambiado la hora local.
      const performedAt =
        original && this.date === localTime(new Date(original.performedAt))
          ? original.performedAt
          : new Date(this.date).toISOString();
      if (original) {
        this.saved.emit(await this.workouts.update(original, performedAt, this.exercises));
        return;
      }
      const saved = await this.workouts.create(performedAt, this.exercises);
      this.exercises = [newExercise()];
      this.reviewing.set(false);
      this.issues.set([]);
      this.date = localTime();
      this.saved.emit(saved);
    } catch (error) {
      if (original && error instanceof WorkoutError && error.status === 409) {
        this.conflict.set(true);
        this.error.set('La sesión ha cambiado. Tus cambios siguen aquí sin guardar.');
      } else if (error instanceof WorkoutError && error.code === 'EXERCISE_NOT_FOUND') {
        this.error.set('Un ejercicio ya no está disponible. Revisa la selección del catálogo.');
      } else if (original && error instanceof WorkoutError && error.status === 404) {
        this.conflict.set(true);
        this.error.set('La sesión ya no está disponible. No se guardaron los cambios.');
      } else {
        this.error.set(
          original
            ? 'No se pudieron confirmar los cambios. Revisa los datos y la conexión.'
            : 'No se pudo confirmar el registro. Comprueba el historial antes de volver a guardar.',
        );
      }
    } finally {
      this.saving.set(false);
    }
  }
}

@Component({
  imports: [IonContent, WorkoutForm],
  template: `<ion-content><app-workout-form (saved)="show($event)" /></ion-content>`,
})
export class Training {
  private readonly router = inject(Router);

  protected show(workout: Workout) {
    return this.router.navigate(['/historial', workout.workoutId]);
  }
}
