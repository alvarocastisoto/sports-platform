import { describe, expect, it } from 'vitest';
import { dictatedText } from './dictated-text';

describe('dictatedText', () => {
  it('keeps unspecified weight mode and the load of each dumbbell', () => {
    const text =
      'Press banca, tres series de ocho con ochenta kilos. ' +
      'Press inclinado, diez, nueve y ocho repeticiones con mancuernas de treinta kilos.';

    expect(dictatedText(text)).toBe(
      'Press banca 3x8 con 80 kg\nPress inclinado 10/9/8 con 30 kg por mancuerna',
    );
  });

  it('keeps exercise names and decimals intact when digits and words are mixed', () => {
    const text =
      'Remo a dos manos, 3 series de ocho repeticiones con 32.5 kg en total. ' +
      'Press, diez, 9 y ocho repeticiones con 12,5 kilos por mancuerna.';

    expect(dictatedText(text)).toBe(
      'Remo a dos manos 3x8 con 32.5 kg total\nPress 10/9/8 con 12,5 kg por mancuerna',
    );
  });

  it('keeps an unknown sentence next to a recognized exercise', () => {
    expect(dictatedText('No sé. Remo, 3 series de 8 con 30 kilos total.')).toBe(
      'No sé.\nRemo 3x8 con 30 kg total',
    );
  });

  it('accepts uniform sets without punctuation from the speech engine', () => {
    expect(dictatedText('press banca tres series de ocho con 80 kilos total')).toBe(
      'press banca 3x8 con 80 kg total',
    );
  });

  it.each([
    'Remo más de tres series de ocho con 35 kilos total',
    'Remo al menos tres series de ocho con 35 kilos total',
    'Remo dos o tres series de ocho con treinta kilos.',
    'Remo, 10,5 repeticiones con 30 kilos.',
    'Remo, dos o tres series de ocho con treinta kilos.',
    'No sé. Tal vez tres series.',
    'Remo, dos series de varias con treinta kilos.',
    'Remo, 3 series de 8 con 30 kilos por lado.',
    'Remo, 3 series de 8 con mancuernas de 30 kilos en total.',
    'Remo, treinta y dos repeticiones con 30 kilos.',
    'Remo, 3 series de 8 con 30 kilos total o quizá más.',
    'Remo 3x8 con 30 kg total',
  ])('preserves unsupported or ambiguous input verbatim: %s', (text) => {
    expect(dictatedText(text)).toBe(text);
  });
});
