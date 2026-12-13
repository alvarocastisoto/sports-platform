import { Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { IonContent } from '@ionic/angular';
import { Profile, ProfileApi } from './profile';

function lines(text: string) {
  return text
    .split('\n')
    .map((line) => line.trim())
    .filter(Boolean);
}

function invalid(items: string[], maxLength: number) {
  return (
    items.length > 10 ||
    new Set(items).size !== items.length ||
    items.some((item) => item.length > maxLength)
  );
}

@Component({
  imports: [IonContent, ReactiveFormsModule, RouterLink],
  templateUrl: './settings.html',
  styles: `
    .page {
      max-width: 46rem;
    }
    label {
      display: grid;
      gap: 0.4rem;
      font-weight: 700;
    }
    small {
      font-weight: 400;
      color: var(--muted);
    }
    input,
    select,
    textarea {
      width: 100%;
      min-width: 0;
      min-height: 48px;
      padding: 0.8rem;
      background: var(--ion-background-color);
      color: var(--ion-text-color);
      border: 1px solid var(--muted);
      border-radius: var(--control);
      font: 400 1rem/1.5 var(--ion-font-family);
    }
    textarea {
      resize: vertical;
    }
  `,
})
export class Settings {
  private readonly api = inject(ProfileApi);
  private request = 0;
  protected readonly zones = ['UTC', ...Intl.supportedValuesOf('timeZone')];
  private readonly builder = inject(FormBuilder).nonNullable;
  protected readonly form = this.builder.group({
    timeZone: '',
    unitSystem: this.builder.control<Profile['unitSystem']>('METRIC'),
    sports: '',
    goals: '',
  });
  protected readonly loading = signal(true);
  protected readonly failed = signal(false);
  protected readonly saving = signal(false);
  protected readonly saved = signal(false);
  protected readonly error = signal('');

  async ionViewWillEnter() {
    if (this.saving()) return;
    const request = ++this.request;
    this.loading.set(true);
    this.failed.set(false);
    this.clearFeedback();
    try {
      const profile = await this.api.get();
      if (request === this.request) this.display(profile);
    } catch {
      if (request === this.request) this.failed.set(true);
    } finally {
      if (request === this.request) this.loading.set(false);
    }
  }

  protected clearFeedback() {
    this.saved.set(false);
    this.error.set('');
  }

  protected async save() {
    if (this.saving() || this.loading() || this.failed()) return;
    this.clearFeedback();
    const values = this.form.getRawValue();
    const timeZone = values.timeZone.trim();
    const sports = lines(values.sports);
    const goals = lines(values.goals);
    if (!timeZone) {
      this.error.set('Indica tu zona horaria.');
      return;
    }
    if (invalid(sports, 50) || invalid(goals, 200)) {
      this.error.set('Revisa los límites de deportes y objetivos y elimina las líneas repetidas.');
      return;
    }
    this.saving.set(true);
    try {
      this.display(
        await this.api.replace({ timeZone, unitSystem: values.unitSystem, sports, goals }),
      );
      this.saved.set(true);
    } catch (error) {
      this.error.set(
        error instanceof RangeError
          ? 'Revisa la zona horaria y los datos del perfil.'
          : 'No se pudo guardar el perfil. Vuelve a intentarlo.',
      );
    } finally {
      this.saving.set(false);
    }
  }

  private display(profile: Profile) {
    this.form.setValue({
      ...profile,
      sports: profile.sports.join('\n'),
      goals: profile.goals.join('\n'),
    });
  }
}
