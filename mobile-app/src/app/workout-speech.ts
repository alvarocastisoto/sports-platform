import { Capacitor, PluginListenerHandle, registerPlugin } from '@capacitor/core';

interface NativeSpeech {
  addListener(event: 'listening', ready: () => void): Promise<PluginListenerHandle>;
  listen(): Promise<{ text: string }>;
  cancel(): Promise<void>;
}

const nativeSpeech = registerPlugin<NativeSpeech>('WorkoutSpeech');
const language = 'es-ES';
const options = { langs: [language], processLocally: true };

interface Recognition {
  lang: string;
  processLocally: boolean;
  onstart: () => void;
  onresult: (event: SpeechRecognitionEvent) => void;
  onerror: (event: SpeechRecognitionErrorEvent) => void;
  onend: () => void;
  start(): void;
  abort(): void;
}

interface RecognitionApi {
  new (): Recognition;
  available?(config: typeof options): Promise<string>;
  install?(config: typeof options): Promise<boolean>;
}

function webApi() {
  const browser: Window & {
    SpeechRecognition?: RecognitionApi;
    webkitSpeechRecognition?: RecognitionApi;
  } = window;
  return browser.SpeechRecognition ?? browser.webkitSpeechRecognition;
}

export async function installSpanish() {
  return webApi()?.install?.(options);
}

export async function listen(signal: AbortSignal, ready: () => void): Promise<string> {
  if (Capacitor.getPlatform() === 'android') {
    const listener = await nativeSpeech.addListener('listening', ready);
    try {
      signal.throwIfAborted();
      signal.addEventListener('abort', () => void nativeSpeech.cancel(), { once: true });
      return (await nativeSpeech.listen()).text;
    } finally {
      await listener.remove();
    }
  }

  const Api = webApi();
  if (!Api?.available) throw new Error('unavailable');
  const status = await Api.available(options);
  signal.throwIfAborted();
  if (status === 'downloadable' && Api.install) throw new Error('downloadable');
  if (status !== 'available') throw new Error('unavailable');

  const recognition = new Api();
  // Una propiedad añadida a un motor antiguo no garantizaría el procesamiento local.
  if (!('processLocally' in recognition)) throw new Error('unavailable');
  recognition.processLocally = true;
  recognition.lang = language;
  return new Promise((resolve, reject) => {
    recognition.onstart = ready;
    recognition.onresult = ({ results }) => {
      if (results[0]?.isFinal) resolve(results[0][0]?.transcript ?? '');
    };
    recognition.onerror = ({ error }) => reject(new Error(error));
    recognition.onend = () => reject(new Error('no-speech'));
    signal.addEventListener('abort', () => recognition.abort(), { once: true });
    recognition.start();
  });
}

export function speechError(error: unknown) {
  const code = error instanceof Error ? error.message : '';
  const reason = error && typeof error === 'object' && 'code' in error ? error.code : code;
  switch (reason) {
    case 'denied':
    case 'not-allowed':
    case 'service-not-allowed':
      return 'Micrófono bloqueado. Revisa los permisos en Ajustes o escribe el entrenamiento.';
    case 'cancelled':
    case 'aborted':
      return 'Dictado cancelado.';
    case 'no-speech':
      return 'No se entendió el dictado. Vuelve a intentarlo o escribe.';
    case 'language-not-supported':
    case 'unavailable':
      return 'Dictado local en español no disponible. Puedes escribir el entrenamiento.';
    default:
      return 'No se pudo dictar. Revisa el micrófono o escribe el entrenamiento.';
  }
}
