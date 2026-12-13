import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { provideIonicAngular } from '@ionic/angular';
import { RunHistory } from './run-history';
import { WorkoutError, Workouts } from './workouts';

it('restarts running history on retry when the cursor no longer exists', async () => {
  const runs = vi
    .fn<Workouts['runs']>()
    .mockResolvedValueOnce({
      items: [
        {
          runId: 'old',
          revision: 1,
          performedAt: '2026-03-01T10:00:00Z',
          distanceMeters: 1000,
          elapsedSeconds: 300,
          elapsedPaceSecondsPerKm: 300,
          movingSeconds: null,
          movingPaceSecondsPerKm: null,
        },
      ],
      nextCursor: 'deleted',
    })
    .mockRejectedValueOnce(new WorkoutError(400))
    .mockResolvedValueOnce({ items: [], nextCursor: null });
  TestBed.configureTestingModule({
    providers: [
      provideIonicAngular(),
      provideRouter([]),
      { provide: Workouts, useValue: { runs } },
    ],
  });
  const fixture = TestBed.createComponent(RunHistory);
  const host: HTMLElement = fixture.nativeElement;
  await fixture.componentInstance.ionViewWillEnter();
  await fixture.whenStable();
  host.querySelector('button')!.click();
  await fixture.whenStable();
  expect(host.querySelector('[role=alert]')).toBeTruthy();
  host.querySelector('button')!.click();
  await fixture.whenStable();
  expect(runs.mock.calls).toEqual([[undefined], ['deleted'], [undefined]]);
  expect(host.textContent).toContain('Aún no has registrado carreras');
});
