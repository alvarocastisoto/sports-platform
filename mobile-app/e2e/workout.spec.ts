import { test, expect, type Page } from '@playwright/test';

async function login(page: Page, username: string) {
  await page.goto('http://localhost:24200');
  await page.getByRole('button', { name: 'Iniciar sesión' }).click();
  await page.locator('#username').fill(username);
  await page.locator('#password').fill(process.env['SPORTS_TEST_PASSWORD']!);
  await page.locator('#kc-login').click();
  await expect(page.getByRole('button', { name: 'Cerrar sesión' })).toBeVisible();
}

test('carrera manual con pausas, edición, aislamiento e historial por deporte', async ({ browser, page }) => {
  test.setTimeout(90000);
  await page.setViewportSize({ width: 360, height: 800 });
  await login(page, 'athlete-one');
  await page.getByRole('link', { name: 'Entrenar', exact: true }).click();
  await page.getByRole('link', { name: 'Carrera', exact: true }).click();
  await page.getByLabel('Fecha y hora local de inicio').fill('2026-03-05T07:29:23');
  await page.getByLabel('Distancia (km)').fill('5,25');
  await page.getByLabel('Duración total').fill('26:15');
  const moving = page.getByLabel('Tiempo en movimiento (opcional)');
  await moving.fill('26:16');
  const save = page.getByRole('button', { name: 'Guardar carrera' });
  await save.click();
  await expect(page.getByRole('alert')).toContainText('no puede superar');
  await moving.fill('24:30');
  await save.click();
  await expect(page.getByText('5:00 min/km', { exact: true })).toBeVisible();
  await expect(page.getByText('4:40 min/km', { exact: true })).toBeVisible();
  await expect(page.getByText('05/03/2026 · 07:29:23')).toBeVisible();

  const other = await browser.newPage();
  try {
    await login(other, 'athlete-two');
    await other.getByRole('link', { name: 'Ver carreras' }).click();
    await expect(other.getByText('Aún no has registrado carreras.')).toBeVisible();
  } finally {
    await other.close();
  }

  await page.getByRole('link', { name: 'Historial', exact: true }).click();
  await page.getByRole('link', { name: 'Carrera', exact: true }).click();
  await page.getByRole('link', { name: /5.25 km/ }).click();
  await page.getByRole('button', { name: 'Editar carrera' }).click();
  const editor = page.locator('form:visible');
  await editor.getByLabel('Tiempo en movimiento (opcional)').fill('');
  await editor.getByLabel('Duración total').fill('31:30');
  await page.getByRole('button', { name: 'Guardar cambios' }).click();
  await expect(page.getByText('6:00 min/km', { exact: true })).toBeVisible();
  await expect(page.getByText('Ritmo en movimiento', { exact: false })).not.toBeVisible();
  await page.getByRole('button', { name: 'Eliminar carrera' }).click();
  await page.getByRole('button', { name: 'Confirmar eliminación' }).click();
  await expect(page.getByText('Aún no has registrado carreras.')).toBeVisible();
});

test('inicio y cierre de sesión OIDC', async ({ page }) => {
  await login(page, 'athlete-one');
  await page.getByRole('button', { name: 'Cerrar sesión' }).click();
  await expect(page.getByRole('button', { name: 'Iniciar sesión' })).toBeVisible();
  for (const port of [28080, 28082]) {
    const result = await page.request.get('http://127.0.0.1:' + port + '/api/v1/workouts');
    expect(result.status()).toBe(401);
  }
});

test('ajustes de perfil persistentes y aislados entre cuentas', async ({ browser, page }) => {
  test.setTimeout(90000);
  await login(page, 'athlete-one');
  await page.getByRole('link', { name: 'Ajustes de perfil' }).click();
  await expect(page.getByLabel('Zona horaria')).toHaveValue('UTC');
  await page.getByLabel('Zona horaria').fill('Europe/Madrid');
  await page.getByLabel('Unidades preferidas').selectOption('IMPERIAL');
  await page.getByLabel('Deportes').fill('Remo\nCarrera');
  await page.getByLabel('Objetivos personales').fill('Correr 5 km');
  await page.getByRole('button', { name: 'Guardar perfil' }).click();
  await expect(page.getByText('Perfil guardado.')).toBeVisible();
  await page.getByRole('link', { name: 'Volver a Inicio' }).click();
  const loaded = page.waitForResponse(
    (response) =>
      response.url().endsWith('/api/v1/users/me') && response.request().method() === 'GET',
  );
  await page.getByRole('link', { name: 'Ajustes de perfil' }).click();
  expect((await loaded).status()).toBe(200);
  await expect(page.getByLabel('Objetivos personales')).toHaveValue('Correr 5 km');
  const other = await browser.newPage({ viewport: { width: 360, height: 800 } });
  try {
    await login(other, 'athlete-two');
    await other.getByRole('link', { name: 'Ajustes de perfil' }).click();
    await expect(other.getByLabel('Zona horaria')).toHaveValue('UTC');
    await expect(other.getByLabel('Unidades preferidas')).toHaveValue('METRIC');
    await expect(other.getByLabel('Deportes')).toHaveValue('');
    await expect(other.getByLabel('Objetivos personales')).toHaveValue('');
  } finally {
    await other.close();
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

test('vista previa editable y confirmación de texto', async ({ page }) => {
  test.setTimeout(60000);
  await login(page, 'athlete-one');
  await page.getByRole('link', { name: 'Entrenar', exact: true }).click();
  await page.getByText('Introducir por texto').click();
  const text = page.getByLabel('Texto del entrenamiento');
  const preview = page.getByRole('button', { name: 'Preparar vista previa' });
  let writes = 0;
  page.on('request', (request) => {
    if (request.method() === 'POST' && request.url().endsWith('/api/v1/workouts')) writes++;
  });
  await text.fill('Sentadilla: 2x8 @ 42 kg');
  await preview.click();
  await expect(page.getByRole('alert')).toContainText('Línea 1');
  await expect(page.getByRole('button', { name: 'Guardar entrenamiento' })).toBeDisabled();
  await text.fill('Sentadilla: 2x8 @ 42,5 kg total RPE 8');
  await preview.click();
  await expect(page.getByText(/Vista previa editable/)).toBeVisible();
  await expect(page.getByLabel('Peso')).toHaveCount(2);
  await expect(page.getByLabel('Peso').first()).toHaveValue('42.5');
  await page.getByLabel('Repeticiones').last().fill('6');
  expect(writes).toBe(0);
  await page.getByRole('button', { name: 'Confirmar y guardar' }).click();
  await expect(page.getByText(/Serie 2 · 6 × 42.5 kg en total/)).toBeVisible();
  expect(writes).toBe(1);
});

test('navegación táctil y borrador mixto sin pérdida de datos', async ({ browser }) => {
  test.setTimeout(60000);
  const page = await browser.newPage({
    viewport: { width: 360, height: 800 },
    hasTouch: true,
    isMobile: true,
    colorScheme: 'dark',
    locale: 'es-ES',
  });
  try {
    await login(page, 'athlete-two');
    const nav = page.getByRole('navigation');
    for (const section of ['Inicio', 'Historial', 'Progreso', 'Entrenar']) {
      const link = nav.getByRole('link', { name: section, exact: true });
      await link.tap();
      await expect(link).toHaveAttribute('aria-current', 'page');
      await expect(link).toBeInViewport({ ratio: 1 });
    }
    await page.getByLabel('Nombre del ejercicio').fill('Remo');
    await page.getByLabel('Unidad').selectOption('lb');
    await page.getByLabel('Carga').selectOption('PER_DUMBBELL');
    await page.getByText('Introducir por texto').tap();
    const text = page.getByLabel('Texto del entrenamiento');
    await text.fill('Sentadilla: 2x8 @ 42 kg');
    const preview = page.getByRole('button', { name: 'Preparar vista previa' });
    await preview.tap();
    await expect(page.getByRole('alert')).toContainText('Línea 1');
    await expect(text).toHaveValue('Sentadilla: 2x8 @ 42 kg');
    await text.fill('Sentadilla: 2x8 @ 42 kg total');
    await preview.tap();
    await expect(page.getByLabel('Peso')).toHaveCount(3);
    await expect(page.getByLabel('Nombre del ejercicio').first()).toHaveValue('Remo');
    await expect(page.getByLabel('Unidad').first()).toHaveValue('lb');
    await expect(page.getByLabel('Carga').first()).toHaveValue('PER_DUMBBELL');
    const form = page.locator('form').filter({ has: page.getByLabel('Peso') });
    for (const width of [360, 430, 1280]) {
      await page.setViewportSize({ width, height: 800 });
      await expect.poll(() => form.evaluate((el) => el.scrollWidth <= el.clientWidth)).toBe(true);
    }
  } finally {
    await page.close();
  }
});

test('alta, búsqueda por alias y selección privada de una variante', async ({ page }) => {
  await login(page, 'athlete-one');
  await page.getByRole('link', { name: 'Entrenar', exact: true }).click();
  await page.getByText('Buscar en mi catálogo').click();
  await page.getByText('Añadir al catálogo').click();
  await page.getByLabel('Nombre del catálogo').fill('Press francés');
  await page.getByLabel('Variante', { exact: true }).fill('Sentado');
  await page.getByLabel('Equipamiento').fill('Barra');
  await page.getByLabel('Alias separados por comas').fill('Tríceps');
  const added = page.waitForResponse(
    (r) => r.url().endsWith('/api/v1/workouts/catalog') && r.request().method() === 'POST',
  );
  await page.getByRole('button', { name: 'Añadir y seleccionar' }).click();
  const entry = await (await added).json();
  await expect(page.getByLabel('Nombre del ejercicio')).toHaveValue('Press francés');
  await page.getByLabel('Nombre del ejercicio').fill('Libre');
  await page.getByText('Buscar en mi catálogo').click();
  await page.getByRole('searchbox').fill('triceps');
  await page.getByRole('button', { name: 'Buscar', exact: true }).click();
  await page.getByRole('button', { name: /Press francés.*Sentado.*Barra/ }).click();
  await page.getByLabel('Repeticiones').fill('8');
  await page.getByLabel('Peso').fill('10');
  const saved = page.waitForResponse(
    (r) => r.url().endsWith('/api/v1/workouts') && r.request().method() === 'POST',
  );
  await page.getByRole('button', { name: 'Guardar entrenamiento' }).click();
  expect((await (await saved).json()).exercises[0].exerciseId).toBe(entry.exerciseId);
});

test('editar desde el historial, revisar el resumen y confirmar el borrado', async ({ page }) => {
  test.setTimeout(90000);
  await login(page, 'athlete-two');
  const nav = page.getByRole('navigation');
  await nav.getByRole('link', { name: 'Entrenar' }).click();
  await page.getByLabel('Nombre del ejercicio').fill('Remo inicial');
  await page.getByLabel('Repeticiones').fill('8');
  await page.getByLabel('Peso').fill('10');
  await page.getByRole('button', { name: 'Guardar entrenamiento' }).click();
  await expect(page.getByRole('heading', { name: 'Remo inicial' })).toBeVisible();
  await nav.getByRole('link', { name: 'Historial' }).click();
  await page.getByText('Ver sesión').first().click();
  await page.getByRole('button', { name: 'Editar sesión' }).click();
  const editor = page.locator('app-workout-form:visible');
  await editor.getByLabel('Fecha y hora local').fill('2026-03-05T13:15');
  await editor.getByLabel('Nombre del ejercicio').fill('Remo corregido');
  await editor.getByRole('button', { name: 'Añadir serie' }).click();
  await editor.getByLabel('Repeticiones').nth(1).fill('6');
  await editor.getByLabel('Peso').nth(1).fill('12');
  await editor.getByRole('button', { name: 'Guardar cambios' }).click();
  await expect(page.getByRole('heading', { name: 'Remo corregido' })).toBeVisible();
  await expect(page.getByText(/Serie 1 · 8 × 10 kg en total/)).toBeVisible();
  await expect(page.getByText(/Serie 2 · 6 × 12 kg en total/)).toBeVisible();
  await nav.getByRole('link', { name: 'Inicio' }).click();
  await expect(page.locator('.metrics strong')).toHaveText(['1', '2']);
  await page.getByRole('link', { name: 'Consultar detalle' }).click();
  await expect(page.getByRole('heading', { name: /05\/03\/2026 · 13:15/ })).toBeVisible();
  await page.getByRole('button', { name: 'Eliminar sesión' }).click();
  await page.getByRole('button', { name: 'Cancelar' }).click();
  await page.getByRole('button', { name: 'Eliminar sesión' }).click();
  await page.getByRole('button', { name: 'Confirmar eliminación' }).click();
  await expect(page.getByText('Aún no has registrado entrenamientos.')).toBeVisible();
  await nav.getByRole('link', { name: 'Inicio' }).click();
  await expect(page.getByText(/Registra tu primer entrenamiento/)).toBeVisible();
});

test('series variables, aclaraciones y correcciones sin guardar el borrador', async ({ page }) => {
  test.setTimeout(90000);
  await page.setViewportSize({ width: 360, height: 800 });
  await login(page, 'athlete-one');
  await page.getByRole('link', { name: 'Entrenar', exact: true }).click();
  await page.getByText('Introducir por texto').click();
  const text = page.getByLabel('Texto del entrenamiento');
  const prepare = async (value: string) => {
    await text.fill(value);
    await page.getByRole('button', { name: 'Preparar vista previa' }).click();
    await expect(text).toBeEnabled();
  };
  const writes: string[] = [];
  page.on('request', (request) => {
    if (/\/api\/v1\/workouts$/.test(request.url()) && request.method() === 'POST') {
      writes.push(request.method());
    }
  });
  await prepare('Press banca 10/8/6 con 80 kg.');
  await expect(page.getByRole('alert')).toContainText('total o por mancuerna');
  await prepare('Press banca 10/8/6 con 80 kg total.');
  await expect(page.getByLabel('Peso')).toHaveCount(3);
  await page.getByLabel('Repeticiones').last().fill('5');
  await prepare('Prensa 3x10 con 60 kg por lado.');
  await expect(page.getByRole('alert')).toContainText('total real');
  await expect(text).toHaveValue('Prensa 3x10 con 60 kg por lado.');
  await prepare(
    'Prensa 3x10 con 125 kg total; Curl alterno 8x20 kg y 10/9/8 con 17,5 kg por mancuerna.',
  );
  await expect(page.getByLabel('Peso')).toHaveCount(10);
  await expect(page.getByLabel('Peso').last()).toHaveValue('17.5');
  await prepare('Corrige ejercicio 3 serie 5 a 15 kg');
  await expect(page.getByRole('alert')).toContainText('número de ejercicio');
  await prepare('Corrige ejercicio 3 serie 4 a 15 kg');
  await expect(page.getByLabel('Peso').last()).toHaveValue('15');
  await prepare('Cambia ejercicio 3 serie 4 a 7 repeticiones');
  await expect(page.getByLabel('Repeticiones').last()).toHaveValue('7');
  await prepare('Cambia ejercicio 1 por Press inclinado');
  await expect(page.getByLabel('Nombre del ejercicio').first()).toHaveValue('Press inclinado');
  await expect(page.getByLabel('Repeticiones').nth(2)).toHaveValue('5');
  await page.getByLabel('Peso').last().press('Enter');
  expect(writes).toHaveLength(0);
  await page.getByRole('button', { name: 'Confirmar y guardar' }).click();
  await expect(page.getByText(/Serie 4 · 7 × 15 kg por mancuerna/)).toBeVisible();
  expect(writes).toHaveLength(1);
});
