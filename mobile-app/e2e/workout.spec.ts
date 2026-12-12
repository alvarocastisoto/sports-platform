import { test, expect, type Page } from '@playwright/test';

async function login(page: Page, username: string) {
  await page.goto('http://localhost:4200');
  await page.getByRole('button', { name: 'Iniciar sesión' }).click();
  await page.locator('#username').fill(username);
  await page.locator('#password').fill(process.env['SPORTS_TEST_PASSWORD']!);
  await page.locator('#kc-login').click();
  await expect(page.getByRole('button', { name: 'Cerrar sesión' })).toBeVisible();
}

test('inicio y cierre de sesión OIDC', async ({ page }) => {
  await login(page, 'athlete-one');
  await page.getByRole('button', { name: 'Cerrar sesión' }).click();
  await expect(page.getByRole('button', { name: 'Iniciar sesión' })).toBeVisible();
  for (const port of [28080, 8082]) {
    const result = await page.request.get('http://127.0.0.1:' + port + '/api/v1/workouts');
    expect(result.status()).toBe(401);
  }
});

test('registro persistente e historial privado', async ({ browser, page }) => {
  test.setTimeout(90000);
  await login(page, 'athlete-one');
  await page.getByRole('link', { name: 'Entrenar', exact: true }).click();
  await page.getByLabel('Nombre del ejercicio').fill('Remo de prueba');
  await page.getByLabel('Repeticiones').fill('8');
  await page.getByLabel('Peso').fill('12.5');
  await page.getByLabel('Carga').selectOption('PER_DUMBBELL');
  await page.getByLabel('RPE opcional').fill('7');
  const created = page.waitForResponse(
    (r) => r.url().endsWith('/api/v1/workouts') && r.request().method() === 'POST',
  );
  await page.getByRole('button', { name: 'Guardar entrenamiento' }).click();
  expect((await created).status()).toBe(201);
  await expect(page.getByText('Remo de prueba').first()).toBeVisible();
  const id = page.url().split('/').pop();
  await page.getByRole('link', { name: 'Historial', exact: true }).click();
  await page.getByText('Ver sesión').first().click();
  await expect(page.getByText(/12.5 kg por mancuerna/).first()).toBeVisible();
  const other = await browser.newPage({
    viewport: { width: 360, height: 740 },
    colorScheme: 'dark',
  });
  try {
    await login(other, 'athlete-two');
    const list = other.waitForResponse(
      (r) => r.url().endsWith('/api/v1/workouts') && r.request().method() === 'GET',
    );

    await other.getByRole('link', { name: 'Historial', exact: true }).click();
    await expect(other.getByText('Aún no has registrado entrenamientos.')).toBeVisible();
    const authorization = await (await list).request().headerValue('authorization');
    if (!authorization) throw new Error('Falta el token de la segunda sesión');
    const denied = await other.request.get('http://localhost:28080/api/v1/workouts/' + id, {
      headers: { authorization },
    });
    expect(denied.status()).toBe(404);
  } finally {
    await other.close();
  }
});
