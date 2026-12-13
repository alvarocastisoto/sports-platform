import { Component, inject, input, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { CatalogExercise, Workouts } from './workouts';

@Component({
  selector: 'app-exercise-picker',
  imports: [FormsModule],
  styleUrl: './training.scss',
  template: `
    @if (exerciseId()) {
      <p role="status">
        Del catálogo
        @if (selection(); as selected) {
          @if (selected.exerciseId === exerciseId()) {
            {{ selected.variant }} {{ selected.equipment }}
          }
        }
      </p>
    }
    <details #panel (keydown.enter)="preventSubmit($event)">
      <summary>Buscar en mi catálogo</summary>
      <label>
        Nombre, variante, equipo o alias
        <input
          type="search"
          maxlength="200"
          [ngModel]="query"
          [ngModelOptions]="{ standalone: true }"
          (ngModelChange)="changeQuery($event)"
          (keydown.enter)="$event.preventDefault(); search()"
          [disabled]="adding()"
        />
      </label>
      <button type="button" class="quiet" (click)="search()" [disabled]="adding()">
        {{ searching() ? 'Buscando…' : 'Buscar' }}
      </button>
      @if (matches(); as results) {
        @for (entry of results; track entry.exerciseId) {
          <button type="button" class="quiet" (click)="choose(entry, panel)" [disabled]="adding()">
            {{ entry.name }} · {{ entry.variant || 'Sin variante' }} ·
            {{ entry.equipment || 'Sin equipo' }}
          </button>
        } @empty {
          <p role="status">Sin coincidencias. Puedes guardar el entrenamiento con un nombre libre.</p>
        }
      }
      <details>
        <summary>Añadir al catálogo</summary>
        <div class="stack">
          <label>Nombre del catálogo<input maxlength="200" [ngModelOptions]="{ standalone: true }" [(ngModel)]="name" /></label>
          <label>Variante<input maxlength="100" [ngModelOptions]="{ standalone: true }" [(ngModel)]="variant" /></label>
          <label>Equipamiento<input maxlength="100" [ngModelOptions]="{ standalone: true }" [(ngModel)]="equipment" /></label>
          <label>Alias separados por comas<input [ngModelOptions]="{ standalone: true }" [(ngModel)]="aliases" /></label>
        </div>
        <button type="button" (click)="create(panel)" [disabled]="!name.trim() || adding()">
          {{ adding() ? 'Añadiendo…' : 'Añadir y seleccionar' }}
        </button>
      </details>
      @if (error()) {
        <p role="alert">{{ error() }}</p>
      }
    </details>
  `,
})
export class ExercisePicker {
  readonly exerciseId = input<string | null>();
  readonly selected = output<CatalogExercise>();
  private readonly workouts = inject(Workouts);
  private revision = 0;
  protected readonly matches = signal<CatalogExercise[] | null>(null);
  protected readonly selection = signal<CatalogExercise | null>(null);
  protected readonly searching = signal(false);
  readonly adding = signal(false);
  protected readonly error = signal('');
  protected query = '';
  protected name = '';
  protected variant = '';
  protected equipment = '';
  protected aliases = '';

  protected preventSubmit(event: Event) {
    if (event.target instanceof HTMLInputElement) event.preventDefault();
  }

  protected changeQuery(value: string) {
    this.query = value;
    this.revision++;
    this.matches.set(null);
    this.error.set('');
    this.searching.set(false);
  }

  protected async search() {
    if (this.adding()) return;
    this.changeQuery(this.query);
    const revision = this.revision;
    this.searching.set(true);
    try {
      const results = await this.workouts.searchCatalog(this.query);
      if (revision === this.revision) this.matches.set(results);
    } catch {
      if (revision === this.revision) this.error.set('No se pudo consultar el catálogo.');
    } finally {
      if (revision === this.revision) this.searching.set(false);
    }
  }

  protected choose(entry: CatalogExercise, panel: HTMLDetailsElement) {
    this.changeQuery('');
    this.selection.set(entry);
    this.selected.emit(entry);
    panel.open = false;
  }

  protected async create(panel: HTMLDetailsElement) {
    if (this.adding() || !this.name.trim()) return;
    this.changeQuery('');
    this.adding.set(true);
    try {
      const entry = await this.workouts.addToCatalog({
        name: this.name,
        variant: this.variant,
        equipment: this.equipment,
        aliases: this.aliases.split(',').map((alias) => alias.trim()).filter(Boolean),
      });
      this.choose(entry, panel);
      this.name = this.variant = this.equipment = this.aliases = '';
    } catch {
      this.error.set('No se pudo añadir. Comprueba los alias y si ya existe el ejercicio.');
    } finally {
      this.adding.set(false);
    }
  }
}
