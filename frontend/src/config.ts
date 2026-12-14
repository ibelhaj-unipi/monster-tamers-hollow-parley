/**
 * Runtime configuration. Every value is public (no secrets in a browser app).
 * The Gateway is the only backend origin this app may call (TR-05).
 */
export interface AppConfig {
  /** Origin of the HTTPS Gateway, e.g. https://localhost:8443 (no path). */
  gatewayOrigin: string
  oidcAuthority: string
  oidcClientId: string
  /** True when running against the in-browser mock backend (`npm run dev:mock`). */
  useMocks: boolean
}

export function parseGatewayOrigin(raw: string): string {
  let url: URL
  try {
    url = new URL(raw)
  } catch {
    throw new Error(`VITE_GATEWAY_URL is not a valid URL: "${raw}"`)
  }
  if (url.protocol !== 'https:') {
    throw new Error('VITE_GATEWAY_URL must use https:// (the Gateway is HTTPS only).')
  }
  if (url.pathname !== '/' || url.search || url.hash || url.username || url.password) {
    throw new Error('VITE_GATEWAY_URL must be an origin only, e.g. https://localhost:8443')
  }
  return url.origin
}

export function loadConfig(env: ImportMetaEnv = import.meta.env): AppConfig {
  return {
    gatewayOrigin: parseGatewayOrigin(env.VITE_GATEWAY_URL ?? 'https://localhost:8443'),
    oidcAuthority: env.VITE_OIDC_AUTHORITY ?? 'https://localhost:8443/auth/realms/hollow-parley',
    oidcClientId: env.VITE_OIDC_CLIENT_ID ?? 'hollow-parley-web',
    useMocks: env.MODE === 'mock',
  }
}

export const config: AppConfig = loadConfig()

// Keycloak registers localhost for both demo ports. Start OIDC on that
// origin so the callback can access the same browser storage.
export function localDemoRedirect(href: string, settings: AppConfig): string | null {
  const url = new URL(href)
  if (
    settings.useMocks ||
    new URL(settings.oidcAuthority).hostname !== 'localhost' ||
    !['http://127.0.0.1:5173', 'http://127.0.0.1:5174'].includes(url.origin) ||
    url.pathname.startsWith('/auth/')
  ) return null

  url.hostname = 'localhost'
  return url.href
}
