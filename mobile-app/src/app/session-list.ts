import { DatePipe } from '@angular/common';
import { Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { IonIcon } from '@ionic/angular';
import { chevronForwardOutline } from 'ionicons/icons';
import { Summary } from './workouts';

@Component({
  selector: 'app-session-list',
  imports: [RouterLink, IonIcon, DatePipe],
  template: `
    @for (item of items(); track item.workoutId) {
      <a [routerLink]="['/historial', item.workoutId]">
        <span class="day" aria-hidden="true"
          >{{ item.performedAt | date: 'dd'
          }}<small>{{ month.format(timestamp(item)) }}</small></span
        >
        <time [attr.datetime]="item.performedAt">
          {{ weekday.format(timestamp(item)) }}
          <small>{{ item.performedAt | date: 'dd/MM/yyyy · HH:mm' }}</small>
        </time>
        @if (history()) {
          <span>Ver sesión</span>
        }
        <ion-icon [icon]="chevron" aria-hidden="true" />
      </a>
    }
  `,
  styles: `
    :host {
      display: block;
    }
    a {
      display: flex;
      align-items: center;
      gap: 0.55rem;
      padding-block: 0.85rem;
      font-size: 0.84rem;
    }
    a + a {
      border-top: 1px solid var(--border);
    }
    a:hover time {
      color: var(--accent);
    }
    time {
      color: var(--ion-text-color);
      font-size: 1rem;
      margin-right: auto;
    }
    time::first-letter {
      text-transform: uppercase;
    }
    small {
      display: block;
      color: var(--muted);
      font-weight: 550;
      font-size: 0.8rem;
    }
    .day {
      background: var(--selected);
      color: var(--accent);
      min-width: 3rem;
      padding: 0.45rem;
      border-radius: var(--control);
      text-align: center;
      font-size: 1.2rem;
      line-height: 1.15;
    }
    .day small {
      color: inherit;
      font-size: 0.7rem;
      font-weight: 750;
      text-transform: uppercase;
      letter-spacing: 0.08em;
    }
    @media (min-width: 25rem) {
      a {
        gap: 0.8rem;
      }
    }
  `,
})
export class SessionList {
  readonly items = input.required<Summary[]>();
  readonly history = input(false);
  protected readonly chevron = chevronForwardOutline;
  protected readonly month = new Intl.DateTimeFormat('es', { month: 'short' });
  protected readonly weekday = new Intl.DateTimeFormat('es', { weekday: 'long' });
  protected timestamp(item: Summary) {
    return Date.parse(item.performedAt);
  }
}
