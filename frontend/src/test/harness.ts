import { setupServer } from 'msw/node'
import { createMemoryHistory } from 'vue-router'
import { mount, flushPromises } from '@vue/test-utils'
import type { Component } from 'vue'
import { createMockAuth } from '@/auth/auth'
import type { AppConfig } from '@/config'
import { createMockBackend } from '@/mocks/handlers'
import { createAppRouter } from '@/router'
import { createServices, ServicesKey } from '@/services'

export const GATEWAY = 'https://localhost:8443'

export const testConfig: AppConfig = {
  gatewayOrigin: GATEWAY,
  oidcAuthority: `${GATEWAY}/auth/realms/hollow-parley`,
  oidcClientId: 'hollow-parley-web',
  useMocks: true,
}

/** Starts the mock Gateway for a test file and records every request URL. */
export function useMockGateway() {
  const { handlers, backend } = createMockBackend(GATEWAY)
  const server = setupServer(...handlers)
  const requests: { method: string; url: string; headers: Headers }[] = []

  server.events.on('request:start', ({ request }) => {
    requests.push({ method: request.method, url: request.url, headers: request.headers })
  })

  beforeAll(() => server.listen({ onUnhandledRequest: 'error' }))
  afterEach(() => {
    server.resetHandlers()
    backend.reset()
    requests.length = 0
  })
  afterAll(() => server.close())

  return { server, backend, requests }
}

export async function mountView(view: Component, path: string, options: { signedIn?: boolean } = {}) {
  const auth = createMockAuth()
  if (options.signedIn ?? true) await auth.signIn()
  const services = createServices(testConfig, auth)
  const router = createAppRouter(auth, createMemoryHistory())
  await router.push(path)
  await router.isReady()
  const wrapper = mount(view, {
    global: {
      plugins: [router],
      provide: { [ServicesKey as symbol]: services },
    },
  })
  await flushPromises()
  return { wrapper, router, services }
}
