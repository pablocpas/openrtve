import { describe, expect, it, vi } from 'vitest';
import { onRequest } from '../functions/_middleware.js';

const ORIGIN = 'https://mi-copia.pages.dev';
const ENV = { AUTH_USER: 'pablo', AUTH_PASS: 'clave-secreta-123' };

function callMiddleware(request, env = ENV) {
  const next = vi.fn(async () => new Response('OK', { status: 200 }));
  return onRequest({ request, env, next }).then((response) => ({ response, next }));
}

describe('middleware de autenticación opcional', () => {
  it('deja pasar todo cuando AUTH_USER o AUTH_PASS no están configuradas', async () => {
    const { response, next } = await callMiddleware(new Request(`${ORIGIN}/`), {});
    expect(response.status).toBe(200);
    expect(next).toHaveBeenCalledTimes(1);
  });

  it('muestra el formulario de acceso en navegación sin sesión y bloquea el proxy con 401', async () => {
    const htmlRes = await callMiddleware(new Request(`${ORIGIN}/`, { headers: { Accept: 'text/html' } }));
    expect(htmlRes.response.status).toBe(401);
    expect(htmlRes.response.headers.get('Content-Type')).toContain('text/html');
    expect(htmlRes.response.headers.get('X-Robots-Tag')).toBe('noindex, nofollow');
    expect(await htmlRes.response.text()).toContain('Acceso privado');
    expect(htmlRes.next).not.toHaveBeenCalled();

    const apiRes = await callMiddleware(new Request(`${ORIGIN}/rtve-proxy/recomsys/recommendation/foo`));
    expect(apiRes.response.status).toBe(401);
    expect(apiRes.response.headers.get('Content-Type')).toContain('text/plain');
    expect(apiRes.next).not.toHaveBeenCalled();
  });

  it('rechaza credenciales incorrectas sin emitir cookie', async () => {
    const { response, next } = await callMiddleware(
      new Request(`${ORIGIN}/_auth/login`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
        body: new URLSearchParams({ username: 'pablo', password: 'mal' }).toString(),
      }),
    );
    expect(response.status).toBe(401);
    expect(response.headers.get('Set-Cookie')).toBeNull();
    expect(await response.text()).toContain('Usuario o contraseña incorrectos');
    expect(next).not.toHaveBeenCalled();
  });

  it('emite cookie firmada válida tras login y permite acceder tanto a la app como al proxy', async () => {
    const login = await callMiddleware(
      new Request(`${ORIGIN}/_auth/login`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
        body: new URLSearchParams({ username: 'pablo', password: 'clave-secreta-123', next: '/?foo=1' }).toString(),
      }),
    );
    expect(login.response.status).toBe(303);
    expect(login.response.headers.get('Location')).toBe('/?foo=1');
    const setCookie = login.response.headers.get('Set-Cookie') ?? '';
    expect(setCookie).toContain('app_session=');
    expect(setCookie).toContain('HttpOnly');
    expect(setCookie).toContain('SameSite=Lax');
    expect(setCookie).toContain('Secure');

    const cookiePair = setCookie.split(';')[0];

    const authedPage = await callMiddleware(new Request(`${ORIGIN}/`, { headers: { Cookie: cookiePair } }));
    expect(authedPage.response.status).toBe(200);
    expect(authedPage.next).toHaveBeenCalledTimes(1);

    const authedProxy = await callMiddleware(
      new Request(`${ORIGIN}/rtve-proxy/portada/play/la-1/index_apps.json`, { headers: { Cookie: cookiePair } }),
    );
    expect(authedProxy.response.status).toBe(200);
    expect(authedProxy.next).toHaveBeenCalledTimes(1);

    // Cambiar la contraseña invalida automáticamente las sesiones existentes.
    const invalidated = await callMiddleware(
      new Request(`${ORIGIN}/`, { headers: { Cookie: cookiePair } }),
      { AUTH_USER: 'pablo', AUTH_PASS: 'otra-clave-distinta' },
    );
    expect(invalidated.response.status).toBe(401);
    expect(invalidated.next).not.toHaveBeenCalled();
  });

  it('ignora redirecciones abiertas y rechaza cookies manipuladas', async () => {
    const login = await callMiddleware(
      new Request(`${ORIGIN}/_auth/login`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
        body: new URLSearchParams({ username: 'pablo', password: 'clave-secreta-123', next: '//evil.example' }).toString(),
      }),
    );
    expect(login.response.headers.get('Location')).toBe('/');

    const forged = await callMiddleware(new Request(`${ORIGIN}/`, { headers: { Cookie: 'app_session=9999999999.invalida' } }));
    expect(forged.response.status).toBe(401);
    expect(forged.next).not.toHaveBeenCalled();
  });
});
