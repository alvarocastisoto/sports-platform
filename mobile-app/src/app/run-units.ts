const maxInteger = 2147483647;

export function meters(kilometers: string) {
  const match = /^(\d+)(?:[.,](\d{1,3}))?$/.exec(kilometers.trim());
  if (!match) return null;
  const value = Number(match[1] + (match[2] ?? '').padEnd(3, '0'));
  return value > 0 && value <= maxInteger ? value : null;
}

export function seconds(duration: string) {
  const match = /^(?:(\d+):)?([0-5]?\d):([0-5]\d)$/.exec(duration.trim());
  if (!match) return null;
  const value = Number(match[1] ?? 0) * 3600 + Number(match[2]) * 60 + Number(match[3]);
  return value > 0 && value <= maxInteger ? value : null;
}

function two(value: number) {
  return String(value).padStart(2, '0');
}

export function duration(value: number) {
  return [Math.floor(value / 3600), Math.floor(value / 60) % 60, value % 60].map(two).join(':');
}

export function pace(value: number) {
  const rounded = Math.round(value);
  return Math.floor(rounded / 60) + ':' + two(rounded % 60) + ' min/km';
}

export function localDate(date: Date) {
  return new Date(date.getTime() - date.getTimezoneOffset() * 60000).toISOString().slice(0, 19);
}
