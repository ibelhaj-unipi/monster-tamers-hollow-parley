import { inject, type App, type InjectionKey } from 'vue'
import { createApiClient } from '@/api/client'
import { createCollectionApi, type CollectionApi } from '@/api/collection'
import { createPlayerApi, type PlayerApi } from '@/api/player'
import { createMockAuth, type AuthService } from '@/auth/auth'
import { createOidcAuth } from '@/auth/oidcAuth'
import type { AppConfig } from '@/config'

export interface Services {
  config: AppConfig
  auth: AuthService
  player: PlayerApi
  collection: CollectionApi
}

const ServicesKey: InjectionKey<Services> = Symbol('services')

export function createServices(config: AppConfig, auth?: AuthService): Services {
  const authService =
    auth ??
    (config.useMocks
      ? createMockAuth()
      : createOidcAuth({ authority: config.oidcAuthority, clientId: config.oidcClientId }))
  const client = createApiClient({ gatewayOrigin: config.gatewayOrigin, tokens: authService })
  return {
    config,
    auth: authService,
    player: createPlayerApi(client),
    collection: createCollectionApi(client, config.useMocks ? 'gateway' : 'collection'),
  }
}

export function provideServices(app: App, services: Services): void {
  app.provide(ServicesKey, services)
}

export function useServices(): Services {
  const services = inject(ServicesKey)
  if (!services) throw new Error('Services were not provided to the app.')
  return services
}

export { ServicesKey }
