import { defineComponent, h } from 'vue'
import { flushPromises, mount } from '@vue/test-utils'
import { http, HttpResponse } from 'msw'
import type { PlayerState } from '@/api/types'
import { createMockAuth } from '@/auth/auth'
import { createServices, ServicesKey } from '@/services'
import { GATEWAY, testConfig, useMockGateway } from '@/test/harness'
import { useOnboarding } from './useOnboarding'

async function setup() {
  const auth = createMockAuth()
  await auth.signIn()
  const services = createServices(testConfig, auth)
  await services.player.provisionProfile()
  await services.player.selectCharter('DROVER')
  const seen: PlayerState[] = []
  let api!: ReturnType<typeof useOnboarding>
  const Host = defineComponent({
    setup() {
      api = useOnboarding((s) => seen.push(s), { pollIntervalMs: 5, maxPolls: 10 })
      return () => h('div')
    },
  })
  const wrapper = mount(Host, { global: { provide: { [ServicesKey as symbol]: services } } })
  const initial = await services.player.getState()
  return { api: () => api, seen, wrapper, initial }
}

describe('useOnboarding', () => {
  const gw = useMockGateway()

  it('starts onboarding with an Idempotency-Key and polls until READY', async () => {
    const { api, seen, initial } = await setup()
    await api().start(initial)
    await vi.waitFor(() => expect(seen.at(-1)?.onboardingStatus).toBe('READY'))

    const post = gw.requests.find((r) => r.method === 'POST' && r.url.endsWith('/onboarding'))
    expect(post?.headers.get('Idempotency-Key')).toMatch(/^[0-9a-f-]{36}$/)
    expect(api().busy.value).toBe(false)
  })

  it('reuses the same Idempotency-Key when the user retries after a failure', async () => {
    const { api, initial } = await setup()
    let attempts = 0
    gw.server.use(
      http.post(`${GATEWAY}/api/v1/players/me/onboarding`, () => {
        attempts += 1
        if (attempts === 1) {
          return HttpResponse.json(
            { code: 'DEPENDENCY_UNAVAILABLE', message: 'Busy.', retryable: true, correlationId: 'c' },
            { status: 503 },
          )
        }
        return HttpResponse.json({ onboardingId: '3a9e5c71-8b2d-4e6f-a1c0-5d7b9f2e4a68', status: 'READY' }, { status: 202 })
      }),
    )

    await api().start(initial)
    await flushPromises()
    expect(api().error.value?.code).toBe('DEPENDENCY_UNAVAILABLE')

    await api().start(initial)
    await flushPromises()

    const keys = gw.requests
      .filter((r) => r.method === 'POST' && r.url.endsWith('/onboarding'))
      .map((r) => r.headers.get('Idempotency-Key'))
    expect(keys).toHaveLength(2)
    expect(keys[0]).toBe(keys[1])
  })

  it('stops polling when the screen is closed', async () => {
    const { api, wrapper, initial } = await setup()
    await api().start(initial)
    wrapper.unmount()
    const before = gw.requests.length
    await new Promise((r) => setTimeout(r, 40))
    expect(gw.requests.length).toBe(before)
  })

  it('does not invent a rules version when Player has not provided one', async () => {
    const { api, initial } = await setup()
    const stateWithoutVersion = { ...initial, rulesVersion: undefined }

    await api().start(stateWithoutVersion)

    expect(api().versionUnavailable.value).toBe(true)
    expect(gw.requests.filter((r) => r.method === 'POST' && r.url.endsWith('/onboarding'))).toHaveLength(0)
  })
})
