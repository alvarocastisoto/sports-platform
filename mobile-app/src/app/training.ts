import {
  Component,
  computed,
  inject,
  input,
  output,
  signal,
  viewChild,
  viewChildren,
} from '@angular/core';
import { FormsModule, NgForm } from '@angular/forms';
import { Router } from '@angular/router';
import { createOutline, chevronDownOutline, addOutline } from 'ionicons/icons';
import { IonContent, IonIcon } from '@ionic/angular';
import { Dictation } from './dictation';
import { ExercisePicker } from './exercise-picker';
import {
  DraftCorrection,
  Exercise,
  ExerciseSet,
  Preview,
  Workout,
  WorkoutError,
  Workouts,
} from './workouts';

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
  imports: [FormsModule, IonIcon, ExercisePicker, Dictation],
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
  protected readonly textLimit = 20000;
  protected text = '';
  protected readonly parsing = signal(false);
  private readonly pickers = viewChildren(ExercisePicker);
  private readonly dictation = viewChild(Dictation);
  protected readonly busy = computed(() => this.formBusy() || !!this.dictation()?.active());
  protected readonly formBusy = computed(
    () => this.saving() || this.parsing() || this.pickers().some((picker) => picker.adding()),
  );
  protected readonly issues = signal<Preview['issues']>([]);
  protected readonly reviewing = signal(false);

  protected appendDictation(transcript: string) {
    this.text = this.text.trim() ? this.text.trimEnd() + '\n' + transcript : transcript;
    this.issues.set([]);
  }

  protected async preview() {
    if (this.busy() || !this.text.trim() || this.text.length > this.textLimit) return;
    this.parsing.set(true);
    this.issues.set([]);
    try {
      const result = await this.workouts.preview(this.text);
      if (result.issues.length) {
        this.issues.set(result.issues);
        return;
      }
      const ambiguous = result.ambiguousExercises ?? [];
      if (result.correction) {
        if (!this.correct(result.correction, ambiguous)) {
          this.issues.set([
            { line: 1, message: 'Comprueba el número de ejercicio y de serie en el borrador.' },
          ]);
          return;
        }
      } else if (!this.append(result.exercises, ambiguous)) {
        return;
      }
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

  protected readonly pendingChoice = new WeakSet<Exercise>();

  protected needsChoice() {
    return this.exercises.some((exercise) => this.pendingChoice.has(exercise));
  }

  private correct(change: DraftCorrection, ambiguous: number[]) {
    const exercise = this.exercises[change.exerciseNumber - 1];
    if (!exercise) return false;
    if (change.exerciseName) {
      exercise.exerciseName = change.exerciseName;
      exercise.exerciseId = change.exerciseId;
      this.pendingChoice.delete(exercise);
      if (ambiguous.includes(change.exerciseNumber)) this.pendingChoice.add(exercise);
      return true;
    }
    if (!change.setNumber) return false;
    const set = exercise.sets[change.setNumber - 1];
    if (!set) return false;
    if (change.repetitions != null) {
      set.repetitions = change.repetitions;
    } else if (change.weight != null && change.weightUnit) {
      set.weight = change.weight;
      set.weightUnit = change.weightUnit;
    } else {
      return false;
    }
    return true;
  }

  private append(incoming: Exercise[], ambiguous: number[]) {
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
    const combined = empty ? incoming : [...this.exercises, ...incoming];
    if (combined.length > 100 || !incoming.length) {
      this.issues.set([{ line: 0, message: 'La sesión debe contener entre 1 y 100 ejercicios.' }]);
      return false;
    }
    this.exercises = combined;
    for (const number of ambiguous) this.pendingChoice.add(incoming[number - 1]);
    return true;
  }

  protected addExercise() {
    this.exercises.push(newExercise());
  }

  protected addSet(exercise: Exercise) {
    exercise.sets.push(newSet());
  }

  protected preventImplicitSave(event: Event) {
    if (event.target instanceof HTMLInputElement) event.preventDefault();
  }

  protected async save(form: NgForm) {
    if (
      this.busy() ||
      this.conflict() ||
      this.needsChoice() ||
      this.text.trim() ||
      form.invalid ||
      !this.date
    )
      return;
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
