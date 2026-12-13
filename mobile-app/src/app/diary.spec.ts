import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { provideIonicAngular } from '@ionic/angular';
import { History } from './history';
import { Home } from './section-page';
import { Training, WorkoutForm } from './training';
import { Exercise, HistoryPage, Workouts } from './workouts';

const last = { workoutId: 'last', performedAt: '2026-03-02T10:00:00Z' };
const prior = { workoutId: 'prior', performedAt: '2026-03-01T10:00:00Z' };
const exercise: Exercise = {
  exerciseName: 'Remo',
  sets: [{ repetitions: 8, weight: 12, weightMode: 'TOTAL', weightUnit: 'kg', rpe: null }],
};

describe('Strength diary', () => {
  const list = vi.fn<Workouts['list']>();
  const detail = vi.fn<Workouts['detail']>();
  const preview = vi.fn<Workouts['preview']>();

  beforeEach(() => {
    vi.resetAllMocks();
    TestBed.configureTestingModule({
      providers: [
        provideIonicAngular(),
        provideRouter([]),
        { provide: Workouts, useValue: { list, detail, preview } },
      ],
    });
  });

  it('keeps recent links on detail failure and shows real counts after retry', async () => {
    list.mockResolvedValue({ items: [last, prior], nextCursor: null });
    detail.mockRejectedValueOnce(new Error()).mockResolvedValue({
      ...last,
      revision: 1,
      exercises: [exercise, { ...exercise, sets: [...exercise.sets, ...exercise.sets] }],
    });
    const fixture = TestBed.createComponent(Home);
    const host: HTMLElement = fixture.nativeElement;
    await fixture.componentInstance.ionViewWillEnter();
    await fixture.whenStable();
    expect(host.querySelector('[role=alert]')?.textContent).toContain('detalle');
    expect(host.querySelector('a[href="/entrenar"]')).toBeTruthy();
    expect(host.querySelectorAll('app-session-list a')).toHaveLength(2);
    host.querySelector('button')!.click();
    await fixture.whenStable();
    expect(detail.mock.calls).toEqual([['last'], ['last']]);
    expect(Array.from(host.querySelectorAll('strong'), (node) => node.textContent)).toEqual([
      '2',
      '3',
    ]);
  });

  it('does not request details for an empty diary', async () => {
    list.mockResolvedValue({ items: [], nextCursor: null });
    const fixture = TestBed.createComponent(Home);
    await fixture.componentInstance.ionViewWillEnter();
    await fixture.whenStable();
    expect(detail).not.toHaveBeenCalled();
    expect(fixture.nativeElement.textContent).toContain('primer entrenamiento');
  });

  it('ignores a stale response and retries the same cursor without losing loaded sessions', async () => {
    let finish!: (page: HistoryPage) => void;
    const stale = new Promise<HistoryPage>((resolve) => {
      finish = resolve;
    });
    list
      .mockReturnValueOnce(stale)
      .mockResolvedValueOnce({ items: [last], nextCursor: 'page2' })
      .mockRejectedValueOnce(new Error())
      .mockResolvedValueOnce({ items: [prior], nextCursor: null });
    const fixture = TestBed.createComponent(History);
    const host: HTMLElement = fixture.nativeElement;
    const first = fixture.componentInstance.ionViewWillEnter();
    await fixture.componentInstance.ionViewWillEnter();
    finish({ items: [prior], nextCursor: null });
    await first;
    await fixture.whenStable();
    host.querySelector('button')!.click();
    await fixture.whenStable();
    expect(host.querySelectorAll('app-session-list a')).toHaveLength(1);
    expect(host.querySelector('[role=alert]')).toBeTruthy();
    host.querySelector('button')!.click();
    await fixture.whenStable();
    expect(list.mock.calls.slice(-2)).toEqual([['page2'], ['page2']]);
    expect(host.querySelectorAll('app-session-list a')).toHaveLength(2);
    expect(host.querySelector('button')).toBeNull();
  });

  it('requires a choice for a duplicate alias even after correcting a saved session', async () => {
    const original = {
      ...last,
      revision: 3,
      exercises: [{ ...exercise, exerciseId: 'old' }],
    };
    preview.mockResolvedValueOnce({
      exercises: [],
      issues: [],
      ambiguousExercises: [1],
      correction: {
        exerciseNumber: 1,
        setNumber: null,
        exerciseName: 'Press',
        exerciseId: null,
        repetitions: null,
        weight: null,
        weightUnit: null,
      },
    });
    const fixture = TestBed.createComponent(WorkoutForm);
    fixture.componentRef.setInput('original', original);
    const host: HTMLElement = fixture.nativeElement;
    await fixture.whenStable();
    const text = host.querySelector('textarea')!;
    text.value = 'Cambia ejercicio 1 por Press';
    text.dispatchEvent(new Event('input'));
    await fixture.whenStable();
    host.querySelector<HTMLButtonElement>('details button')!.click();
    await fixture.whenStable();
    expect(host.querySelector<HTMLInputElement>('article > label input')!.value).toBe('Press');
    expect(host.querySelector<HTMLInputElement>('article input[step="0.001"]')!.value).toBe('12');
    expect(original.exercises[0].exerciseName).toBe('Remo');
    expect(host.textContent).not.toContain('Del catálogo');
    const save = host.querySelector<HTMLButtonElement>('[type=submit]')!;
    expect(save.disabled).toBe(true);
    host.querySelector<HTMLButtonElement>('article > button.quiet')!.click();
    await fixture.whenStable();
    expect(save.disabled).toBe(false);
  });

  it.each([
    ['Unidad', 'lb'],
    ['Carga', 'PER_DUMBBELL'],
  ])('preserves a manual %s selection through preview failure and retry', async (field, value) => {
    preview
      .mockRejectedValueOnce(new Error())
      .mockResolvedValueOnce({ exercises: [exercise], issues: [] });
    const fixture = TestBed.createComponent(Training);
    const host: HTMLElement = fixture.nativeElement;
    await fixture.whenStable();
    const select = Array.from(host.querySelectorAll('select')).find((node) =>
      node.closest('label')?.textContent?.trim().startsWith(field),
    )!;
    select.value = value;
    select.dispatchEvent(new Event('change'));
    const text = host.querySelector('textarea')!;
    text.value = 'Remo 1x8 12 kg total';
    text.dispatchEvent(new Event('input'));
    await fixture.whenStable();
    const submit = host.querySelector<HTMLButtonElement>('[type=submit]')!;
    expect(submit.disabled).toBe(true);
    const prepare = host.querySelector<HTMLButtonElement>('details button')!;
    prepare.click();
    await fixture.whenStable();
    expect(text.value).toBe('Remo 1x8 12 kg total');
    expect(host.querySelector('[role=alert]')).toBeTruthy();
    prepare.click();
    await fixture.whenStable();
    expect(host.querySelectorAll('article')).toHaveLength(2);
    expect(select.value).toBe(value);
    expect(text.value).toBe('');
    expect(submit.disabled).toBe(false);
  });
});
