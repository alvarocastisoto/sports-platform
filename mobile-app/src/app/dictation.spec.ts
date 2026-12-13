import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { provideIonicAngular } from '@ionic/angular';
import { WorkoutForm } from './training';
import { Workouts } from './workouts';

class LocalRecognition {
  static available = vi.fn(async () => 'available');
  static install = vi.fn(async () => false);
  static current: LocalRecognition;
  lang = '';
  processLocally = false;
  onstart!: () => void;
  onerror!: (event: { error: string }) => void;
  onend!: () => void;
  onresult!: (event: unknown) => void;
  abort = vi.fn();
  start() {
    LocalRecognition.current = this;
    this.onstart();
  }
  finish(transcript: string) {
    this.onresult({ results: [{ isFinal: true, 0: { transcript } }] });
    this.onend();
  }
}

describe('Workout dictation', () => {
  const preview = vi.fn();
  const create = vi.fn();
  beforeEach(() => {
    vi.resetAllMocks();
    vi.stubGlobal('SpeechRecognition', LocalRecognition);
    TestBed.configureTestingModule({
      providers: [
        provideIonicAngular(),
        provideRouter([]),
        { provide: Workouts, useValue: { preview, create } },
      ],
    });
  });
  afterEach(() => vi.unstubAllGlobals());

  async function render() {
    const fixture = TestBed.createComponent(WorkoutForm);
    await fixture.whenStable();
    const host: HTMLElement = fixture.nativeElement;
    const mic = host.querySelector<HTMLButtonElement>('app-dictation button')!;
    const text = host.querySelector('textarea')!;
    text.value = 'Remo 1x8 con 10 kg total';
    text.dispatchEvent(new Event('input'));
    await fixture.whenStable();
    mic.click();
    await fixture.whenStable();
    return { fixture, host, text, mic, engine: LocalRecognition.current };
  }

  it('listens locally after the user acts, appends the final result and waits for review', async () => {
    const { fixture, host, text, engine } = await render();
    expect(engine.lang).toBe('es-ES');
    expect(engine.processLocally).toBe(true);
    expect(host.textContent).toContain('Escuchando');
    expect(text.disabled).toBe(true);
    expect(host.querySelector<HTMLButtonElement>('[type=submit]')!.disabled).toBe(true);
    engine.finish('Press banca, tres series de ocho con ochenta kilos.');
    await vi.waitFor(() => expect(text.disabled).toBe(false));
    await fixture.whenStable();
    expect(text.value).toBe('Remo 1x8 con 10 kg total\nPress banca 3x8 con 80 kg');
    expect(text.disabled).toBe(false);
    expect(host.querySelector('details')!.open).toBe(true);
    expect(preview).not.toHaveBeenCalled();
    expect(create).not.toHaveBeenCalled();
  });

  it('keeps overlong dictation editable without sending or truncating it', async () => {
    const { fixture, host, text, engine } = await render();
    const speech = 'a'.repeat(20000);
    engine.finish(speech);
    await vi.waitFor(() => expect(text.disabled).toBe(false));
    await fixture.whenStable();
    expect(text.value).toBe('Remo 1x8 con 10 kg total\n' + speech);
    expect(host.querySelector('[role=alert]')?.textContent).toContain('20 000');
    expect(host.querySelector<HTMLButtonElement>('details button')!.disabled).toBe(true);
    expect(preview).not.toHaveBeenCalled();
  });

  it.each(['cancel', 'navigate', 'destroy'])('discards late results on %s', async (action) => {
    const { fixture, text, mic, engine } = await render();
    if (action === 'cancel') mic.click();
    if (action === 'navigate') await TestBed.inject(Router).navigateByUrl('/');
    if (action === 'destroy') fixture.destroy();
    expect(engine.abort).toHaveBeenCalledOnce();
    engine.finish('Texto tardío');
    await fixture.whenStable();
    expect(text.value).toBe('Remo 1x8 con 10 kg total');
    expect(preview).not.toHaveBeenCalled();
  });

  it.each([
    ['not-allowed', 'bloqueado'],
    ['audio-capture', 'micrófono'],
    ['no-speech', 'No se entendió'],
  ])('recovers from %s', async (error, message) => {
    const { fixture, host, text, engine } = await render();
    engine.onerror({ error });
    await vi.waitFor(() => expect(text.disabled).toBe(false));
    await fixture.whenStable();
    expect(host.textContent).toContain(message);
    expect(text.disabled).toBe(false);
    expect(text.value).toBe('Remo 1x8 con 10 kg total');
  });

  it('does not use a remote-only engine', async () => {
    const start = vi.fn();
    vi.stubGlobal(
      'SpeechRecognition',
      class {
        start = start;
      },
    );
    const { host, text } = await render();
    expect(start).not.toHaveBeenCalled();
    expect(host.textContent).toContain('no disponible');
    expect(text.disabled).toBe(false);
  });

  it('requires a separate action for the language download and keeps typing available', async () => {
    LocalRecognition.available.mockResolvedValueOnce('downloadable');
    const { host, fixture, text } = await render();
    expect(LocalRecognition.install).not.toHaveBeenCalled();
    host.querySelector<HTMLButtonElement>('app-dictation .quiet')!.click();
    await fixture.whenStable();
    expect(LocalRecognition.install).toHaveBeenCalledOnce();
    expect(host.textContent).toContain('No se pudo instalar');
    expect(text.disabled).toBe(false);
  });
});
