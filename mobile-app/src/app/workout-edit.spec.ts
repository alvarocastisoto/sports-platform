import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { provideIonicAngular } from '@ionic/angular';
import { Detail } from './history';
import { Session } from './session';
import { Workout, WorkoutError, Workouts } from './workouts';

describe('Workout changes', () => {
  const original: Workout = {
    workoutId: 'session',
    revision: 3,
    performedAt: '2026-02-01T10:12:34.123456Z',
    exercises: [
      {
        exerciseId: 'entry',
        exerciseName: 'Remo',
        sets: [{ repetitions: 8, weight: 12, weightUnit: 'kg', weightMode: 'TOTAL', rpe: null }],
      },
    ],
  };
  const detail = vi.fn<Workouts['detail']>();
  const update = vi.fn<Workouts['update']>();
  const remove = vi.fn<Workouts['remove']>();

  async function render() {
    vi.resetAllMocks();
    detail.mockResolvedValue(original);
    TestBed.configureTestingModule({
      providers: [
        provideIonicAngular(),
        provideRouter([]),
        { provide: Workouts, useValue: { detail, update, remove } },
      ],
    });
    const fixture = TestBed.createComponent(Detail);
    await fixture.componentInstance.ionViewWillEnter();
    await fixture.whenStable();
    const host: HTMLElement = fixture.nativeElement;
    const click = async (label: string) => {
      const button = Array.from(host.querySelectorAll('button')).find(
        (element) => element.textContent.trim() === label,
      )!;
      button.click();
      await fixture.whenStable();
    };
    return { fixture, host, click };
  }

  it('keeps the original instant and draft on conflict until an explicit reload', async () => {
    const { fixture, host, click } = await render();
    update.mockRejectedValue(new WorkoutError(409));
    await click('Editar sesión');
    const reps = host.querySelector<HTMLInputElement>('.fields input[step="1"]')!;
    reps.value = '9';
    reps.dispatchEvent(new Event('input'));
    await fixture.whenStable();
    await click('Guardar cambios');
    expect(update).toHaveBeenCalledWith(original, original.performedAt, [
      expect.objectContaining({
        exerciseId: 'entry',
        sets: [expect.objectContaining({ repetitions: 9 })],
      }),
    ]);
    expect(original.exercises[0].sets[0].repetitions).toBe(8);
    expect(host.querySelector('[role=alert]')?.textContent).toContain('ha cambiado');
    expect(reps.value).toBe('9');
    expect(host.querySelector<HTMLButtonElement>('[type=submit]')?.disabled).toBe(true);
    detail.mockResolvedValue({ ...original, revision: 4, exercises: [] });
    await click('Descartar cambios y recargar');
    expect(detail).toHaveBeenCalledTimes(2);
    expect(host.querySelector('form')).toBeNull();
    expect(update).toHaveBeenCalledTimes(1);
  });

  it('requires confirmation again after a stale deletion', async () => {
    const { host, click } = await render();
    remove.mockRejectedValue(new WorkoutError(409));
    await click('Eliminar sesión');
    await click('Cancelar');
    expect(remove).not.toHaveBeenCalled();
    await click('Eliminar sesión');
    await click('Confirmar eliminación');
    expect(remove).toHaveBeenCalledWith(original);
    expect(host.querySelector('[role=alert]')?.textContent).toContain('ha cambiado');
    const next = { ...original, revision: 4 };
    detail.mockResolvedValue(next);
    await click('Recargar sesión');
    expect(host.textContent).not.toContain('Confirmar eliminación');
    expect(remove).toHaveBeenCalledTimes(1);
  });
});

describe('Diary reads during navigation', () => {
  afterEach(() => vi.unstubAllGlobals());

  it.each(['PUT', 'DELETE'])('waits for the pending %s before reloading', async (method) => {
    TestBed.configureTestingModule({
      providers: [{ provide: Session, useValue: { accessToken: async () => 'test' } }],
    });
    const workouts = TestBed.inject(Workouts);
    const workout = {
      workoutId: 'session',
      revision: 3,
      performedAt: '2026-03-05T10:00:00Z',
      exercises: [],
    };
    let finish!: (response: Response) => void;
    const pending = new Promise<Response>((resolve) => (finish = resolve));
    const request = vi
      .fn<typeof fetch>()
      .mockReturnValueOnce(pending)
      .mockResolvedValueOnce(Response.json({ items: [], nextCursor: null }));
    vi.stubGlobal('fetch', request);
    const write =
      method === 'PUT'
        ? workouts.update(workout, workout.performedAt, workout.exercises)
        : workouts.remove(workout);
    const history = workouts.list();
    await new Promise((resolve) => setTimeout(resolve, 0));
    expect(request).toHaveBeenCalledExactlyOnceWith(
      '/api/v1/workouts/session?revision=3',
      expect.objectContaining({ method }),
    );
    finish(
      method === 'PUT'
        ? Response.json({ ...workout, revision: 4 })
        : new Response(null, { status: 204 }),
    );
    await write;
    expect(await history).toEqual({ items: [], nextCursor: null });
    expect(request).toHaveBeenCalledTimes(2);
  });
});
