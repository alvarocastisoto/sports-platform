const numbers = new Map<string, string>([
  ['uno', '1'],
  ['dos', '2'],
  ['tres', '3'],
  ['cuatro', '4'],
  ['cinco', '5'],
  ['seis', '6'],
  ['siete', '7'],
  ['ocho', '8'],
  ['nueve', '9'],
  ['diez', '10'],
  ['once', '11'],
  ['doce', '12'],
  ['trece', '13'],
  ['catorce', '14'],
  ['quince', '15'],
  ['dieciséis', '16'],
  ['diecisiete', '17'],
  ['dieciocho', '18'],
  ['diecinueve', '19'],
  ['veinte', '20'],
  ['treinta', '30'],
  ['cuarenta', '40'],
  ['cincuenta', '50'],
  ['sesenta', '60'],
  ['setenta', '70'],
  ['ochenta', '80'],
  ['noventa', '90'],
  ['cien', '100'],
]);

function quantity(token: string): string | undefined {
  return /^\d+$/.test(token) ? token : numbers.get(token.toLowerCase());
}

function sets(text: string): string | undefined {
  const uniform = /^(\S+) series de (\S+)(?: repeticiones)?$/i.exec(text);
  if (uniform) {
    const count = quantity(uniform[1]);
    const reps = quantity(uniform[2]);
    return count && reps ? `${count}x${reps}` : undefined;
  }

  const list = /^(\S+(?:, \S+)*) y (\S+) repeticiones$/i.exec(text);
  // «Treinta y dos» podría ser un único número.
  if (!list || /(?:treinta|enta)$/i.test(list[1])) return undefined;
  const reps = [...list[1].split(', '), list[2]].map(quantity);
  return reps.every(Boolean) ? reps.join('/') : undefined;
}

function exercise(sentence: string): string | undefined {
  const boundary =
    /^(.+?), (.+)$/.exec(sentence) ?? /^([^,]+?) (\S+ series de .+)$/i.exec(sentence);
  if (!boundary) return undefined;
  const [, name, body] = boundary;
  // Sin coma, un cuantificador podría acabar formando parte del nombre.
  if (
    / (?:o|y|a|entre|unas?|aproximadamente|de|al menos|como mucho|hasta|casi|quizás?)$/i.test(name)
  ) {
    return undefined;
  }
  const match =
    /^(.+) con (mancuernas de )?(\S+?) *(?:kilos?|kg)(?: (total|en total|totales|por mancuerna))?\.?$/i.exec(
      body,
    );
  if (!match) return undefined;
  const [, series, dumbbells, load, mode] = match;
  const repetitions = sets(series);
  const weight = /^\d+[.,]\d+$/.test(load) ? load : quantity(load);
  if (!repetitions || !weight || (dumbbells && mode)) return undefined;

  const line = `${name} ${repetitions} con ${weight} kg`;
  if (dumbbells || mode?.toLowerCase() === 'por mancuerna') return line + ' por mancuerna';
  return mode ? line + ' total' : line;
}

export function dictatedText(text: string): string {
  const parts = text.split(/((?<=\.)\s+|\r?\n)/);
  for (let index = 0; index < parts.length; index += 2) {
    const line = exercise(parts[index].trim());
    if (!line) continue;
    parts[index] = line;
    if (index > 0) parts[index - 1] = '\n';
    if (index + 1 < parts.length) parts[index + 1] = '\n';
  }
  return parts.join('');
}
