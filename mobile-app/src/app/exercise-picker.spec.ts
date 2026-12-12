import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { provideIonicAngular } from '@ionic/angular';
import { Training } from './training';
import { CatalogExercise, Workouts } from './workouts';

const entry: CatalogExercise = {
  exerciseId: 'private-id',
  name: 'Press francés',
  variant: 'Sentado',
  equipment: 'Barra',
  aliases: ['Tríceps'],
};

describe('Exercise catalog in training', () => {
  const searchCatalog = vi.fn<Workouts['searchCatalog']>();
  const addToCatalog = vi.fn<Workouts['addToCatalog']>();
  const create = vi.fn<Workouts['create']>();

  beforeEach(() => {
    vi.resetAllMocks();
    TestBed.configureTestingModule({
      providers: [
        provideIonicAngular(),
        provideRouter([]),
        { provide: Workouts, useValue: { searchCatalog, addToCatalog, create } },
      ],
    });
  });

  async function render() {
    const fixture = TestBed.createComponent(Training);
    const host: HTMLElement = fixture.nativeElement;
    await fixture.whenStable();
    const picker = host.querySelector('app-exercise-picker')!;
    const fill = async (input: HTMLInputElement, value: string) => {
      input.value = value;
      input.dispatchEvent(new Event('input'));
      await fixture.whenStable();
    };
    const click = async (text: string) => {
      const button = Array.from(picker.querySelectorAll('button')).find((node) =>
        node.textContent.includes(text),
      )!;
      button.click();
      await fixture.whenStable();
    };
    return { fixture, host, picker, fill, click };
  }

  it('discards late results, selects a variant and clears the association on manual edits', async () => {
    let finish!: (results: CatalogExercise[]) => void;
    searchCatalog
      .mockReturnValueOnce(new Promise((resolve) => (finish = resolve)))
      .mockResolvedValueOnce([entry]);
    const { fixture, host, picker, fill, click } = await render();
    const query = picker.querySelector<HTMLInputElement>('[type=search]')!;
    await fill(query, 'anterior');
    await click('Buscar');
    await fill(query, 'triceps');
    await click('Buscar');
    finish([]);
    await fixture.whenStable();
    expect(searchCatalog.mock.calls).toEqual([['anterior'], ['triceps']]);
    expect(picker.textContent).toContain('Barra');
    await click('Sentado');
    const name = host.querySelector<HTMLInputElement>('article > label input')!;
    expect(name.value).toBe('Press francés');
    expect(picker.querySelector('[role=status]')?.textContent).toContain('Sentado');
    await fill(name, 'Nombre libre');
    expect(picker.querySelector('[role=status]')).toBeNull();
    expect(addToCatalog).not.toHaveBeenCalled();
  });

  it('locks a valid workout until the new variant is selected', async () => {
    let finish!: (result: CatalogExercise) => void;
    const pending = new Promise<CatalogExercise>((resolve) => (finish = resolve));
    addToCatalog.mockReturnValueOnce(pending);
    create.mockRejectedValue(new Error());
    const { fixture, host, picker, fill, click } = await render();
    const name = host.querySelector<HTMLInputElement>('article > label input')!;
    const submit = host.querySelector<HTMLButtonElement>('[type=submit]')!;
    await fill(name, 'Ejercicio anterior');
    await fill(host.querySelector<HTMLInputElement>('.fields input[min="1"][step="1"]')!, '8');
    await fill(host.querySelector<HTMLInputElement>('.fields input[min="0"]')!, '10');
    await fill(picker.querySelector<HTMLInputElement>('details details input')!, entry.name);
    await click('Añadir y seleccionar');

    expect(name.matches(':disabled')).toBe(true);
    expect(submit.disabled).toBe(true);
    host.querySelector('form')!.dispatchEvent(new Event('submit', { cancelable: true }));
    await fixture.whenStable();
    expect(create).not.toHaveBeenCalled();
    expect(name.value).toBe('Ejercicio anterior');

    finish(entry);
    await pending;
    await fixture.whenStable();
    expect(name.matches(':disabled')).toBe(false);
    expect(name.value).toBe(entry.name);
    expect(submit.disabled).toBe(false);
    submit.click();
    await fixture.whenStable();
    expect(create.mock.calls[0][1][0]).toMatchObject({
      exerciseId: entry.exerciseId,
      exerciseName: entry.name,
    });
  });

  it('creates only on request and submits the selected ID with the workout', async () => {
    addToCatalog.mockResolvedValue(entry);
    create.mockRejectedValue(new Error());
    const { fixture, host, picker, fill, click } = await render();
    const inputs = picker.querySelectorAll<HTMLInputElement>('details details input');
    for (const [index, value] of ['Press francés', 'Sentado', 'Barra', ' Tríceps, '].entries()) {
      await fill(inputs[index], value);
    }
    await click('Añadir y seleccionar');
    expect(addToCatalog).toHaveBeenCalledWith({
      name: entry.name, variant: entry.variant, equipment: entry.equipment, aliases: entry.aliases,
    });
    await fill(host.querySelector<HTMLInputElement>('.fields input[min="1"][step="1"]')!, '8');
    await fill(host.querySelector<HTMLInputElement>('.fields input[min="0"]')!, '10');
    host.querySelector<HTMLButtonElement>('[type=submit]')!.click();
    await fixture.whenStable();
    expect(create.mock.calls[0][1][0]).toMatchObject({
      exerciseId: entry.exerciseId,
      exerciseName: entry.name,
    });
  });
});
