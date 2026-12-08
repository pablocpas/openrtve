/**
 * Cabecera oficial de RTVE Play (`rtve.tablet.android`) y seguimiento seguro de
 * redirecciones dentro de `*.rtve.es` para los reenvíos de Cloudflare Pages.
 *
 * La versión se mantiene al día junto con `OfficialClient.kt` (verificada por
 * `tools/vigilancia_apk.py`), sin llamadas externas adicionales en tiempo de ejecución.
 */

export const OFFICIAL_APP_VERSION = '8.9.3';
export const OFFICIAL_API_USER_AGENT = `App-RtvePlay-Android-${OFFICIAL_APP_VERSION}`;
const MAX_REDIRECTS = 3;

export function isAllowedRtveUrl(value) {
  try {
    const u = new URL(value);
    const host = u.hostname.toLowerCase();
    return u.protocol === 'https:' && !u.username && !u.password && (!u.port || u.port === '443') && (host === 'rtve.es' || host.endsWith('.rtve.es'));
  } catch {
    return false;
  }
}

/** Sigue redirecciones a mano elevando `http://` a `https://` y sin salir de `*.rtve.es`. */
export async function fetchRtveSafe(target, headers) {
  let current = target;
  for (let hop = 0; hop <= MAX_REDIRECTS; hop++) {
    const res = await fetch(current, { redirect: 'manual', headers });
    if (res.status < 300 || res.status >= 400) return res;
    if (hop === MAX_REDIRECTS) return null;
    const location = res.headers.get('Location');
    if (!location) return null;
    const resolved = new URL(location, current).href.replace(/^http:\/\//i, 'https://');
    if (!isAllowedRtveUrl(resolved)) return null;
    current = resolved;
  }
  return null;
}
