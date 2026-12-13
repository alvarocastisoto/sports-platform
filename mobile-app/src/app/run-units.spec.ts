import { duration, meters, pace, seconds } from './run-units';

describe('Running units', () => {
  it('converts whole meters exactly with either decimal separator', () => {
    expect(meters('1,001')).toBe(1001);
    expect(meters('0.01')).toBe(10);
    expect(meters('42.195')).toBe(42195);
    for (const invalid of ['', '0', '-1', '0.0001', '1e3', '2147483.648']) {
      expect(meters(invalid)).toBeNull();
    }
  });

  it('keeps hours and seconds, including durations longer than a day', () => {
    expect(seconds('5:01')).toBe(301);
    expect(seconds('1:02:03')).toBe(3723);
    expect(seconds(duration(90001))).toBe(90001);
    for (const invalid of ['', '00:00', '60:00', '1:60', '-1:01', '1:2', '999999:00:00']) {
      expect(seconds(invalid)).toBeNull();
    }
  });

  it('rounds pace for display with carry into the next minute', () => {
    expect(pace(299.8)).toBe('5:00 min/km');
    expect(pace(345)).toBe('5:45 min/km');
  });
});
