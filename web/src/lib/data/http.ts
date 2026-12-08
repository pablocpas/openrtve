import { requireAllowed } from '../domain/hostPolicy';

/** Por qué no llegó el contenido; la UI lo explica en el sitio, con su reintento. */
export type LoadError =
  | { type: 'offline' }
  | { type: 'timeout' }
  | { type: 'http'; status: number }
  | { type: 'unknown' };

export class HttpStatusError extends Error {
  constructor(readonly status: number) {
    super(`HTTP ${status}`);
  }
}

export class TimeoutError extends Error {}

export function toLoadError(error: unknown): LoadError {
  if (error instanceof HttpStatusError) return { type: 'http', status: error.status };
  if (error instanceof TimeoutError) return { type: 'timeout' };
  if (error instanceof DOMException && error.name === 'TimeoutError') return { type: 'timeout' };
  if (typeof navigator !== 'undefined' && navigator.onLine === false) return { type: 'offline' };
  // `fetch` falla con TypeError cuando no hay red o se corta la conexión.
  if (error instanceof TypeError) return { type: 'offline' };
  return { type: 'unknown' };
}

export const isAbort = (error: unknown) => error instanceof DOMException && error.name === 'AbortError';

const TIMEOUT_MS = 15_000;

/**
 * Catálogo, portadas, recomendaciones y previews van por la propia web (`/rtve-proxy/...`):
 * en Cloudflare Pages las reenvían `functions/rtve-proxy/*` con las cabeceras de la app
 * oficial y sin enviar el `Origin` de esta web a RTVE; en desarrollo, el proxy de Vite.
 * Solo vídeo (`ztnr`/CDN), Widevine e imágenes (`<img>` sin `Origin`) van directos.
 */
const PROXIED_HOSTS: Record<string, string> = {
  'api.rtve.es': 'rtve-proxy/api',
  'api2.rtve.es': 'rtve-proxy/api2',
  'www.rtve.es': 'rtve-proxy/www',
  'recomsys.rtve.es': 'rtve-proxy/recomsys',
  'videopreviews.rtve.es': 'rtve-proxy/previews',
};

export function proxyHrefFor(url: string): string | null {
  if (typeof document === 'undefined') return null;
  const parsed = new URL(url);
  const prefix = PROXIED_HOSTS[parsed.hostname.toLowerCase()];
  if (!prefix) return null;
  return new URL(`./${prefix}${parsed.pathname}${parsed.search}`, document.baseURI).href;
}

export interface FetchOptions {
  signal?: AbortSignal;
  /** Revalida con el servidor (`no-cache`) sin añadir cabeceras que disparen preflight CORS. */
  revalidate?: boolean;
  /** Para tokens de DRM: ni se guarda ni se reutiliza. */
  noStore?: boolean;
}

/**
 * GET de texto a un host de RTVE. Solo HTTPS a `rtve.es` y sus subdominios, con tiempo
 * máximo y reenvío por la propia web para no exponer `Origin` a los servicios de catálogo.
 */
export async function getText(url: string, options: FetchOptions = {}): Promise<string> {
  requireAllowed(url);
  const proxiedHref = proxyHrefFor(url);
  const href = proxiedHref ?? url;
  const proxied = proxiedHref != null;
  const timeout = AbortSignal.timeout(TIMEOUT_MS);
  const signal = options.signal ? AbortSignal.any([options.signal, timeout]) : timeout;
  let response: Response;
  try {
    response = await fetch(href, {
      signal,
      credentials: proxied ? 'same-origin' : 'omit',
      referrerPolicy: 'no-referrer',
      cache: options.noStore ? 'no-store' : options.revalidate ? 'no-cache' : 'default',
    });
  } catch (error) {
    if (timeout.aborted && !options.signal?.aborted) throw new TimeoutError('Tiempo agotado');
    throw error;
  }
  if (!response.ok) throw new HttpStatusError(response.status);
  // Las redirecciones directas también deben quedarse en RTVE.
  if (response.url && !proxied) requireAllowed(response.url);
  return response.text();
}
