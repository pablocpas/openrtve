/**
 * Cloudflare Pages Function: reenvío de portadas, configuración y endpoints JSON de `www.rtve.es`.
 *
 * Acotada a `play/.../index_apps.json`, `m/configs/.../*.json`, `api/...` y `servicios/...`,
 * solo GET desde la propia web y sin seguir redirecciones fuera de `*.rtve.es`.
 */
import { fetchRtveSafe, OFFICIAL_API_USER_AGENT } from '../../../lib/officialClient.js';

const UPSTREAM = 'https://www.rtve.es/';
const MAX_QUERY_LENGTH = 512;
const SAFE_PATH = /^(?:play\/(?:[a-z0-9-]+\/)*index_apps\.json|m\/configs\/[A-Za-z0-9/._-]+\.json|api\/[A-Za-z0-9/._-]+|servicios\/[A-Za-z0-9/._-]+)$/;
const SAFE_QUERY = /^[A-Za-z0-9\-._~%&=,/:+]*$/;

function cacheSecondsFor(path) {
  if (path.startsWith('play/')) return 90;
  if (path.startsWith('m/configs/')) return 1800;
  return 300;
}

export async function onRequestGet({ request, params, waitUntil }) {
  const site = request.headers.get('Sec-Fetch-Site');
  if (site && site !== 'same-origin' && site !== 'none') return text(403, 'Solo para la propia app');

  const path = Array.isArray(params.path) ? params.path.join('/') : String(params.path ?? '');
  const query = new URL(request.url).search.slice(1);
  if (!SAFE_PATH.test(path) || path.includes('..') || query.length > MAX_QUERY_LENGTH || !SAFE_QUERY.test(query)) {
    return text(403, 'Destino no permitido');
  }

  const target = `${UPSTREAM}${path}${query ? `?${query}` : ''}`;
  const ttl = cacheSecondsFor(path);
  const cache = typeof caches !== 'undefined' ? caches.default : null;
  const cacheKey = cache ? new Request(target) : null;
  if (cache && cacheKey) {
    const cached = await cache.match(cacheKey);
    if (cached) return cached;
  }

  let upstream;
  try {
    upstream = await fetchRtveSafe(target, { 'User-Agent': OFFICIAL_API_USER_AGENT });
  } catch {
    return text(504, 'RTVE no responde');
  }
  if (!upstream) return text(502, 'Redirección de RTVE no permitida');

  const response = new Response(upstream.body, {
    status: upstream.status,
    headers: {
      'Content-Type': upstream.headers.get('Content-Type') ?? 'application/json',
      'Cache-Control': upstream.ok ? `public, max-age=${ttl}` : 'no-store',
      'X-Content-Type-Options': 'nosniff',
    },
  });
  if (cache && cacheKey && upstream.ok) waitUntil?.(cache.put(cacheKey, response.clone()));
  return response;
}

function text(status, body) {
  return new Response(body, { status, headers: { 'Content-Type': 'text/plain; charset=utf-8', 'Cache-Control': 'no-store' } });
}
