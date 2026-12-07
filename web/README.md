# OpenRTVE web

> La instancia web pública (`openrtve.pages.dev`) ha sido retirada por
> requerimiento de RTVE. El repositorio despliega ahora en ese dominio únicamente
> la página estática de aviso de [`../web-notice/`](../web-notice/). El código de
> la app web se conserva aquí para desarrollo y autoalojamiento.

La app de OpenRTVE como web instalable (PWA), para escritorio, Android e iPhone/iPad.
Svelte 5 + TypeScript + Vite, con Shaka Player para el vídeo. La lógica es la de la app
de Android, portada: mismas reglas de clasificación, orden de episodios, secciones de
las fichas y "Seguir viendo".

## Qué pasa por el servidor

- **Los archivos de la app** (~1 MB): la primera vez y en cada actualización; después
  arranca desde la caché del navegador.
- **Las recomendaciones de RTVE** (`recomsys`: Similares, búsquedas predefinidas y
  rankings), que solo responden a páginas de `www.rtve.es`. Las reenvía
  `functions/rtve-proxy/recomsys/`, una Cloudflare Pages Function: solo esas rutas, solo
  para la propia app y con 5 minutos de caché.
- **Las portadas de sección sin CORS**, en `functions/rtve-proxy/portada/`: únicamente
  rutas `play/.../index_apps.json` de `www.rtve.es`, con 90 segundos de caché, como
  respaldo cuando el navegador bloquea la petición directa.

El catálogo, las imágenes, el vídeo y las licencias van directos del navegador de cada
usuario a RTVE. No hay cuentas, cookies de seguimiento ni analítica.

Al entrar se muestra un aviso sobre la independencia del proyecto, el origen de los
vídeos y los derechos de sus titulares. Se recuerda durante la sesión de esa pestaña
y puede volver a abrirse desde **Ajustes → Aviso sobre los contenidos**. Un enlace
directo a un vídeo no inicia el reproductor hasta cerrar el aviso.

El aviso y **Ajustes → Derechos y solicitudes de retirada** usan el contacto definido
en `src/lib/ui/rightsContact.ts` (cámbialo si despliegas una copia propia).

## Rendimiento

Decisiones medidas que conviene no deshacer sin volver a medir:

- **Imágenes en las variantes de la web oficial** (`src/lib/data/imageSizing.ts`):
  `v/{id}/?w=400`, `p/{id}/imgposter/?h=400`, `?w=1600` en cabeceras… El servicio
  de RTVE redimensiona al vuelo: una variante que nadie ha pedido tarda de medio
  segundo a seis (o responde 503); las que pide www.rtve.es ya están hechas y salen
  en ~50 ms. Pedir "el tamaño justo" de cada tarjeta era más lento, no más rápido.
- **La portada carga primero las filas visibles** y el resto en segundo plano, de
  una en una, con la página ya cargada y el scroll quieto. Cargarlas al llegar a
  ellas cortaba la inercia del scroll en el móvil.
- **Sin `content-visibility` ni `backdrop-filter`**: el primero hacía que las filas
  cambiasen de alto al pintarse (la página saltaba al deslizar); el segundo se
  recalculaba en cada fotograma bajo las barras fijas y fallaba al repintar.
- **El service worker** guarda la app (el reproductor y Shaka, con prioridad baja)
  y las imágenes de RTVE, como la caché de disco de Coil en Android.

## Vídeo y DRM

| Navegador | Contenido protegido |
|---|---|
| Chrome, Edge, Firefox, Brave (escritorio y Android) | Widevine |
| Safari (iPhone/iPad, iOS 17.1+) | Variante sin cifrar que RTVE publica para dispositivos sin Widevine (misma calidad) |

## Ejecutar en local

Necesitas [Node.js](https://nodejs.org/) 22 o superior (Vite 8 requiere Node `>=20.19` o `>=22.12`):

```sh
npm install
npm run dev        # http://localhost:5173 (incluye los proxies locales)
npm test           # lógica; con LIVE=1 también contra la API real de RTVE
npm run check      # tipos
```

`npm run build` falla si lo que se descarga para arrancar pasa de 55 KB de JS o 8 KB de
CSS comprimidos (`STARTUP_BUDGET_KB` en `vite.config.ts`): lo demás (pantallas,
reproductor, Shaka) va en trozos aparte.

## Autoalojar tu propia copia en Cloudflare Pages

### Sin terminal (desde el navegador)

Es la opción más sencilla si quieres usarla en móvil, iPhone/iPad u ordenador (HTTPS
gratis para Widevine y PWA, con los proxies ya integrados):

1. Haz **Fork** del repositorio en GitHub.
2. En [Cloudflare](https://dash.cloudflare.com/), ve a *Workers & Pages → Create →
   Pages → Connect to Git* y selecciona tu fork.
3. Elige un nombre propio para el proyecto y configura:
   - **Root directory**: `web`
   - **Build command**: `npm run build`
   - **Build output directory**: `dist`
4. Guarda y despliega. `.nvmrc` selecciona Node 22 y Cloudflare compila
   automáticamente `functions/rtve-proxy/` junto con `dist/`.

### Desde la terminal (con Wrangler)

```sh
npx wrangler login   # una vez
npm run deploy       # compila dist/ y te pide el nombre de tu proyecto en Cloudflare Pages
```

### Proteger con usuario y contraseña (opcional)

Si quieres que tu despliegue en Cloudflare Pages sea privado, define dos variables
de entorno cifradas (*Secret*) en **Settings → Variables and Secrets** del proyecto
(en *Production* y, si quieres, en *Preview*):

- `AUTH_USER`: el usuario.
- `AUTH_PASS`: la contraseña.

Vuelve a desplegar (o crea un nuevo despliegue desde *Deployments → Retry deployment*).
Mientras existan esas dos variables, `functions/_middleware.js` pide usuario y
contraseña antes de servir la web o los proxies y guarda la sesión 30 días en una
cookie firmada `HttpOnly`. Si no se definen, la protección queda desactivada.

`npm run deploy` sube también las funciones de `functions/`. `public/_headers` fija la
caché (los recursos con hash, para siempre; la página y el service worker, siempre
revalidados) y las cabeceras de seguridad. En otro alojamiento hay que reenviar
`/rtve-proxy/recomsys/*` a `https://recomsys.rtve.es/*` y `/rtve-proxy/portada/*` a
`https://www.rtve.es/*` de la misma forma.

Para probar las funciones de Cloudflare en local: `npm run build && npx wrangler pages dev dist`.
