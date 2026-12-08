import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { getText, proxyHrefFor } from '../src/lib/data/http';

const SITE = 'https://openrtve.pages.dev/';

describe('reenvío de peticiones JSON de RTVE por la propia web', () => {
  let fetchMock: ReturnType<typeof vi.fn>;

  beforeEach(() => {
    vi.stubGlobal('document', { baseURI: SITE });
    fetchMock = vi.fn().mockImplementation(async () => new Response('{}'));
    vi.stubGlobal('fetch', fetchMock);
  });
  afterEach(() => vi.unstubAllGlobals());

  it('reenvía api, api2, www, recomsys y previews por /rtve-proxy/ con same-origin', async () => {
    const cases: [string, string][] = [
      ['https://api.rtve.es/api/collection/27.json', `${SITE}rtve-proxy/api/api/collection/27.json`],
      ['https://api2.rtve.es/api/lives/agr-directos/1/directos.json', `${SITE}rtve-proxy/api2/api/lives/agr-directos/1/directos.json`],
      ['https://www.rtve.es/play/la-1/index_apps.json', `${SITE}rtve-proxy/www/play/la-1/index_apps.json`],
      ['https://recomsys.rtve.es/recommendation/program?source=apps&item=/pr/1&did=', `${SITE}rtve-proxy/recomsys/recommendation/program?source=apps&item=/pr/1&did=`],
      ['https://videopreviews.rtve.es/tiivii-previews/api/sprite?idasset=1', `${SITE}rtve-proxy/previews/tiivii-previews/api/sprite?idasset=1`],
    ];

    for (const [original, expected] of cases) {
      expect(proxyHrefFor(original)).toBe(expected);
      await getText(original);
    }

    expect(fetchMock.mock.calls.map(([href]) => href)).toEqual(cases.map(([, expected]) => expected));
    expect(fetchMock.mock.calls.every(([, init]) => init?.credentials === 'same-origin')).toBe(true);
  });

  it('otros subdominios permitidos de RTVE (p. ej. un VTT en img.rtve.es) van directos sin credenciales', async () => {
    const vtt = 'https://img.rtve.es/vtt/123.vtt';
    expect(proxyHrefFor(vtt)).toBeNull();
    await getText(vtt);

    expect(fetchMock.mock.calls[0][0]).toBe(vtt);
    expect(fetchMock.mock.calls[0][1]?.credentials).toBe('omit');
  });

  it('un fallo HTTP propaga HttpStatusError sin reintentar fuera del proxy', async () => {
    fetchMock.mockResolvedValueOnce(new Response('not found', { status: 404 }));
    await expect(getText('https://api.rtve.es/api/videos/1.json')).rejects.toThrow('HTTP 404');
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });
});
