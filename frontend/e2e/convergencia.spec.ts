import { test, expect } from '@playwright/test';

test('a failed confirmation retry associates its field error and allows correction', async ({ page }) => {
  await page.goto('/preparar');
  await page.getByRole('button', { name: 'Empezar las preguntas' }).click();
  await expect(page).toHaveURL(/\/responder\/nombreCompleto$/);
  const requests: { key: string | undefined; body: unknown }[] = [];
  const message = 'Corrige el nombre después de reintentar la confirmación.';
  await page.route('**/sessions/*/answers/nombreCompleto', route => {
    const request = route.request();
    requests.push({ key: request.headers()['idempotency-key'], body: request.postDataJSON() });
    return route.fulfill({ status: requests.length === 1 ? 503 : 422, contentType: 'application/problem+json',
      headers: { 'Retry-After': '0' }, body: JSON.stringify(requests.length === 1
        ? { code: 'DEPENDENCY_UNAVAILABLE', detail: 'Intenta confirmar otra vez.', retryable: true }
        : { code: 'VALIDATION_ERROR', detail: 'Revisa la respuesta indicada.', retryable: false,
          errors: [{ fieldId: 'nombreCompleto', pointer: '/value', code: 'INVALID_VALUE', message }] }),
    });
  });
  const input = page.getByLabel('Nombre de prueba', { exact: true });
  await input.fill('Ana Demo');
  await page.getByRole('button', { name: 'Guardar y continuar' }).click();
  await page.getByRole('button', { name: 'Reintentar confirmación' }).click();
  await expect(input).toBeFocused();
  await expect(input).toHaveAttribute('aria-invalid', 'true');
  await expect(page.getByText(message, { exact: true })).toHaveCount(1);
  await expect(input).toHaveValue('Ana Demo');
  expect(requests).toHaveLength(2); expect(requests[1]).toEqual(requests[0]);
  await page.unroute('**/sessions/*/answers/nombreCompleto');
  await input.fill('Ana Corregida Demo');
  await page.getByRole('button', { name: 'Guardar y continuar' }).click();
  await expect(page).toHaveURL(/\/responder\/domicilio$/);
});

test('server field validation is announced through the focused input and can be corrected', async ({ page }) => {
  await page.goto('/preparar');
  await page.getByRole('button', { name: 'Empezar las preguntas' }).click();
  await expect(page).toHaveURL(/\/responder\/nombreCompleto$/);
  const message = 'Revisa el nombre de prueba antes de continuar.';
  await page.route('**/sessions/*/answers/nombreCompleto', route => route.fulfill({ status: 422, contentType: 'application/problem+json',
    body: JSON.stringify({ code: 'VALIDATION_ERROR', detail: 'Revisa la respuesta indicada.', retryable: false,
      errors: [{ fieldId: 'nombreCompleto', pointer: '/value', code: 'INVALID_CHARACTERS', message }],
    }),
  }));
  const input = page.getByLabel('Nombre de prueba', { exact: true });
  await input.fill('Ana Demo');
  await page.getByRole('button', { name: 'Guardar y continuar' }).click();
  await expect(input).toBeFocused();
  await expect(input).toHaveAttribute('aria-invalid', 'true');
  await expect(page.getByText(message, { exact: true })).toHaveCount(1);
  await expect(input).toHaveValue('Ana Demo');
  await page.unroute('**/sessions/*/answers/nombreCompleto');
  await input.fill('Ana Corregida Demo');
  await page.getByRole('button', { name: 'Guardar y continuar' }).click();
  await expect(page).toHaveURL(/\/responder\/domicilio$/);
});

test('a terminal PDF response clears access and offers an explicit new example', async ({ page }) => {
  const base = 'http://localhost:8080/api/v1';
  const creation = await page.request.post(base + '/sessions', { data: { templateId: 'taller-demo', templateVersion: 'v1', inputMode: 'EXAMPLE' } });
  expect(creation.status()).toBe(201);
  const created = await creation.json();
  const access = { sessionId: created.session.sessionId, token: created.accessToken, expiresAt: created.session.expiresAt };
  const headers = { Authorization: 'Bearer ' + access.token };
  let revision = 0;
  for (const [field, value] of [['nombreCompleto', 'Ana Demo'], ['domicilio', 'Calle Demo 123'], ['distrito', 'centro'], ['taller', 'manualidades'], ['turno', 'manana']]) {
    const saved = await page.request.patch(`${base}/sessions/${access.sessionId}/answers/${field}`, {
      headers: { ...headers, 'Idempotency-Key': crypto.randomUUID() }, data: { value, confirmed: true, expectedRevision: revision++ },
    });
    expect(saved.status()).toBe(200);
  }
  const exported = await page.request.post(`${base}/sessions/${access.sessionId}/export`, {
    headers: { ...headers, 'Idempotency-Key': crypto.randomUUID() }, data: { expectedRevision: revision, reviewConfirmed: true },
  });
  expect(exported.status()).toBe(200);
  await page.addInitScript(value => localStorage.setItem('pasoclaro.access.v1', JSON.stringify(value)), access);
  await page.goto('/resultado');
  await page.route('**/exports/*/content', route => route.fulfill({ status: 410, contentType: 'application/problem+json',
    body: JSON.stringify({ code: 'SESSION_EXPIRED', detail: 'El tiempo para recuperar este avance terminó.', retryable: false }),
  }));
  let creations = 0;
  page.on('request', request => { if (request.method() === 'POST' && request.url() === base + '/sessions') creations++; });
  await page.getByRole('button', { name: 'Descargar PDF' }).click();
  await expect(page).toHaveURL(/\/avance-no-disponible$/);
  expect(await page.evaluate(() => localStorage.getItem('pasoclaro.access.v1'))).toBeNull();
  await expect(page.getByRole('link', { name: 'Comenzar otro ejemplo' })).toBeVisible();
  expect(creations).toBe(0);
  const cleanup = await page.request.delete(`${base}/sessions/${access.sessionId}`, { headers });
  expect(cleanup.status()).toBe(204);
});
