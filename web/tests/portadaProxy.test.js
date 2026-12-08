import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { onRequestGet as portadaGet } from '../functions/rtve-proxy/portada/[[path]].js';
import { onRequestGet as apiGet } from '../functions/rtve-proxy/api/[[path]].js';
import { onRequestGet as wwwGet } from '../functions/rtve-proxy/www/[[path]].js';
import { onRequestGet as previewsGet } from '../functions/rtve-proxy/previews/[[path]].js';
import { OFFICIAL_API_USER_AGENT } from '../lib/officialClient.js';

const SITE = 'https://openrtve.pages.dev/';
const PORTADA = 'https://www.rtve.es/play/la-1/index_apps.json';

describe('funciones de reenvío de RTVE', () => {
  const upstream = vi.fn();

  beforeEach(() => {
    upstream.mockReset().mockResolvedValue(new Response('{"rows":[]}', { headers: { 'Content-Type': 'application/json' } }));
    vi.stubGlobal('fetch', upstream);
    vi.stubGlobal('caches', { default: { match: async () => undefined, put: async () => undefined } });
  });
  afterEach(() => vi.unstubAllGlobals());

  const callPortada = (path, init = {}) =>
    portadaGet({
      request: new Request(`${SITE}rtve-proxy/portada/${path}${init.query ?? ''}`, {
        headers: init.site ? { 'Sec-Fetch-Site': init.site } : {},
      }),
      params: { path: path.split('/') },
      waitUntil: undefined,
    });

  it('reenvía una portada de sección de www.rtve.es con el User-Agent oficial', async () => {
    const response = await callPortada('play/la-1/index_apps.json', { site: 'same-origin' });
    expect(response.status).toBe(200);
    expect(await response.text()).toBe('{"rows":[]}');
    expect(upstream.mock.calls[0][0]).toBe(PORTADA);
    expect(upstream.mock.calls[0][1].headers).toEqual({ 'User-Agent': OFFICIAL_API_USER_AGENT });
  });

  it('no reenvía otras rutas, parámetros ni peticiones de otras webs', async () => {
    expect((await callPortada('play/la-1/index.html')).status).toBe(403);
    expect((await callPortada('api/videos/1.json')).status).toBe(403);
    expect((await callPortada('play/la-1/index_apps.json', { query: '?x=1' })).status).toBe(403);
    expect((await callPortada('play/la-1/index_apps.json', { site: 'cross-site' })).status).toBe(403);
    expect(upstream).not.toHaveBeenCalled();
  });

  it('no sigue redirecciones fuera de la portada', async () => {
    upstream.mockResolvedValue(new Response(null, { status: 302, headers: { Location: 'https://example.com/' } }));
    expect((await callPortada('play/la-1/index_apps.json')).status).toBe(502);
  });

  it('api no cachea tokens DRM ni búsquedas y eleva redirecciones http dentro de rtve.es', async () => {
    const tokenRes = await apiGet({
      request: new Request(`${SITE}rtve-proxy/api/api/token/12345`, { headers: { 'Sec-Fetch-Site': 'same-origin' } }),
      params: { path: ['api', 'token', '12345'] },
      waitUntil: undefined,
    });
    expect(tokenRes.status).toBe(200);
    expect(tokenRes.headers.get('Cache-Control')).toBe('no-store');
    expect(upstream.mock.calls[0][1].headers).toEqual({ 'User-Agent': OFFICIAL_API_USER_AGENT });

    upstream.mockReset();
    upstream
      .mockResolvedValueOnce(new Response(null, { status: 301, headers: { Location: 'http://api2.rtve.es/api/lives/1.json' } }))
      .mockResolvedValueOnce(new Response('{"page":{}}', { headers: { 'Content-Type': 'application/json' } }));

    const liveRes = await apiGet({
      request: new Request(`${SITE}rtve-proxy/api/api/lives/1.json`, { headers: { 'Sec-Fetch-Site': 'same-origin' } }),
      params: { path: ['api', 'lives', '1.json'] },
      waitUntil: undefined,
    });
    expect(liveRes.status).toBe(200);
    expect(upstream.mock.calls.map(([url]) => url)).toEqual([
      'https://api.rtve.es/api/lives/1.json',
      'https://api2.rtve.es/api/lives/1.json',
    ]);
  });

  it('www admite portadas y configs y rechaza páginas arbitrarias', async () => {
    const cfg = await wwwGet({
      request: new Request(`${SITE}rtve-proxy/www/m/configs/rtve_play/2027/estructura.json`, { headers: { 'Sec-Fetch-Site': 'same-origin' } }),
      params: { path: ['m', 'configs', 'rtve_play', '2027', 'estructura.json'] },
      waitUntil: undefined,
    });
    expect(cfg.status).toBe(200);
    expect(cfg.headers.get('Cache-Control')).toBe('public, max-age=1800');

    const denied = await wwwGet({
      request: new Request(`${SITE}rtve-proxy/www/index.html`, { headers: { 'Sec-Fetch-Site': 'same-origin' } }),
      params: { path: ['index.html'] },
      waitUntil: undefined,
    });
    expect(denied.status).toBe(403);
  });

  it('previews envía tiivii-previews-customer-id sin User-Agent de API', async () => {
    const res = await previewsGet({
      request: new Request(`${SITE}rtve-proxy/previews/tiivii-previews/api/sprite?idasset=99`, { headers: { 'Sec-Fetch-Site': 'same-origin' } }),
      params: { path: ['tiivii-previews', 'api', 'sprite'] },
      waitUntil: undefined,
    });
    expect(res.status).toBe(200);
    expect(upstream.mock.calls[0][1].headers).toEqual({ 'tiivii-previews-customer-id': 'rtve' });
  });
});
