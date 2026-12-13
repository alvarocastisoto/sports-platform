import { Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';

@Component({
  selector: 'app-sport-switch',
  imports: [RouterLink],
  template: `
    <div role="group" aria-label="Deporte">
      <a [routerLink]="base()" [attr.aria-current]="running() ? null : 'page'">Fuerza</a>
      <a [routerLink]="base() + '/carrera'" [attr.aria-current]="running() ? 'page' : null"
        >Carrera</a
      >
    </div>
  `,
  styles: `
    div {
      display: inline-flex;
      padding: 0.25rem;
      background: var(--surface);
      border: 1px solid var(--border);
      border-radius: 1rem;
      margin-bottom: var(--gap);
    }
    a {
      padding: 0.75rem 1.25rem;
      border-radius: var(--control);
    }
    a[aria-current] {
      background: var(--lime);
      color: var(--ink);
    }
  `,
})
export class SportSwitch {
  readonly base = input.required<'/entrenar' | '/historial'>();
  readonly running = input(false);
}
