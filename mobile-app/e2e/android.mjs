// Ejecutar solo contra un AVD desechable con el backend de start-dev --android.
import { _android as android, expect } from '@playwright/test';
import { readFileSync } from 'node:fs';
import { setTimeout as delay } from 'node:timers/promises';

const pkg = 'com.sportsplatform.mobile';
const { username, password } = JSON.parse(readFileSync('../.local/dev-credentials.json', 'utf8'));
const [device] = await android.devices();
if (!device || !device.serial().startsWith('emulator-')) throw new Error('Se requiere un emulador');
device.setDefaultTimeout(45000);

async function browserPage(context, selector) {
  for (let attempt = 0; attempt < 90; attempt++) {
    for (const page of context.pages()) {
      if (
        new URL(page.url()).origin === 'http://localhost:8180' &&
        (await page.locator(selector).isVisible())
      ) {
        return page;
      }
    }
    await delay(500);
  }
  throw new Error('Keycloak no mostró el formulario del navegador');
}

try {
  const browser = await device.launchBrowser();
  console.log('Chrome iniciado');
  await device.shell('am start -W -n ' + pkg + '/.MainActivity');
  const page = await (await device.webView({ pkg })).page();
  page.setDefaultTimeout(30000);
  const button = (name) => page.getByRole('button', { name });
  await button('Iniciar sesión').click();
  console.log('WebView iniciada');
  const login = await browserPage(browser, '#username');
  const auth = new URL(login.url()).searchParams;
  expect(auth.get('code_challenge_method')).toBe('S256');
  expect(auth.get('client_id')).toBe('sports-platform-android');
  await login.locator('#username').fill(username);
  const passwordField = login.locator('#password');
  await passwordField.fill(password);
  // El teclado de Android puede cubrir el botón de envío en una pestaña de Chrome.
  await passwordField.press('Enter', { noWaitAfter: true });
  await button('Cerrar sesión').waitFor();
  console.log('Login PKCE y retorno a Android correctos');
  await page.getByRole('link', { name: 'Entrenar', exact: true }).click();
  expect(await page.evaluate(() => window.Capacitor.isPluginAvailable('WorkoutSpeech'))).toBe(true);
  const permission = pkg + ' android.permission.RECORD_AUDIO';
  const status = page.locator('app-dictation [role=status]');
  await device.shell('pm set-permission-flags ' + permission + ' user-fixed');
  await button('Dictar entrenamiento').click();
  await expect(status).toHaveText(/Micrófono bloqueado|Dictado local en español no disponible/);
  console.log('Android sin permiso:', await status.innerText());
  await device.shell('pm clear-permission-flags ' + permission + ' user-fixed');
  await device.shell('pm grant ' + permission);
  await button('Dictar entrenamiento').click();
  await expect(status).toHaveText(/Escuchando|no disponible|No se entendió|No se pudo dictar/);
  console.log('Android con permiso:', await status.innerText());
  if (await button('Cancelar dictado').isVisible()) {
    await button('Cancelar dictado').click();
    await expect(status).toHaveText('Dictado cancelado.');
  }
  await page.getByText('Introducir por texto').click();
  const text = page.getByLabel('Texto del entrenamiento');
  await text.fill('Remo: 2x8 @ 12 kg');
  await button('Preparar vista previa').click();
  await page.getByText(/Línea 1/).waitFor();
  await text.fill('Remo: 2x8 @ 12 kg total');
  await button('Preparar vista previa').click();
  await page.getByLabel('Repeticiones').last().fill('6');
  const created = page.waitForResponse(
    (r) => r.request().method() === 'POST' && r.url().endsWith('/api/v1/workouts'),
  );
  await button('Confirmar y guardar').click();
  expect((await created).status()).toBe(201);
  await page
    .getByText(/Serie 2 · 6 × 12 kg en total/)
    .first()
    .waitFor();
  await page.getByRole('link', { name: 'Historial', exact: true }).click();
  await page.getByText('Ver sesión').first().click();
  await page
    .getByText(/Serie 2 · 6 × 12 kg en total/)
    .last()
    .waitFor();
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
  await device.shell('input keyevent KEYCODE_BACK');
  await page.waitForURL('https://localhost/historial');
  console.log('Parser, registro, historial, detalle y atrás correctos');
  await button('Cerrar sesión').click();
  const logout = await browserPage(browser, '#kc-logout');
  await logout.locator('#kc-logout').click({ noWaitAfter: true });
  await button('Iniciar sesión').waitFor();
  await expect
    .poll(
      async () =>
        (await device.shell('dumpsys activity activities'))
          .toString()
          .split('\n')
          .some((line) => /topResumedActivity|mResumedActivity/.test(line) && line.includes(pkg)),
      { timeout: 15000 },
    )
    .toBe(true);
  console.log('Logout y retorno a la aplicación correctos');
} catch (error) {
  // Los errores completos de Playwright pueden incluir URLs de autorización y credenciales.
  console.error(
    error.name,
    error.stack?.split('\n').find((line) => line.includes('android.mjs:')),
  );
  process.exitCode = 1;
} finally {
  await device.close();
}
