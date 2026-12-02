import { flushPromises } from '@vue/test-utils'
import { http, HttpResponse } from 'msw'
import AccountView from './AccountView.vue'
import { GATEWAY, mountView, useMockGateway } from '@/test/harness'

describe('AccountView', () => {
  const gw = useMockGateway()

  it('provisions the profile once, then shows committed state', async () => {
    const { wrapper } = await mountView(AccountView, '/account')

    const calls = gw.requests.map((r) => `${r.method} ${new URL(r.url).pathname}`)
    expect(calls).toEqual(['POST /api/v1/players/me', 'GET /api/v1/players/me/state'])
    expect(wrapper.text()).toContain('Not chosen yet')
    expect(wrapper.find('[data-test="standing"]').text()).toBe('0')
    expect(wrapper.text()).toContain('1 · Initiate')
    expect(wrapper.find('a[href="/account/charter"]').exists()).toBe(true)
    expect(wrapper.text()).toContain('Choose your Charter first.')
  })

  it('shows a very large Standing exactly as the server sent it', async () => {
    gw.backend.player.state.standing = '900719925474099312345'
    gw.backend.player.state.rank = 3
    const { wrapper } = await mountView(AccountView, '/account')
    expect(wrapper.find('[data-test="standing"]').text()).toBe('900719925474099312345')
    expect(wrapper.text()).toContain('3 · Warden')
  })

  it('shows a retryable error with its reference when the Gateway is down, and recovers', async () => {
    gw.server.use(
      http.get(`${GATEWAY}/api/v1/players/me/state`, () =>
        HttpResponse.json(
          { code: 'DEPENDENCY_UNAVAILABLE', message: 'The game server is busy.', retryable: true, correlationId: 'gw-42' },
          { status: 503 },
        ),
      ),
    )
    const { wrapper } = await mountView(AccountView, '/account')
    expect(wrapper.get('[role="alert"]').text()).toContain('The game server is busy.')
    expect(wrapper.text()).toContain('gw-42')
    expect(wrapper.text()).not.toMatch(/rebuff/i)

    gw.server.resetHandlers()
    await wrapper.get('[role="alert"] button').trigger('click')
    await flushPromises()
    expect(wrapper.find('[role="alert"]').exists()).toBe(false)
    expect(wrapper.find('[data-test="standing"]').text()).toBe('0')
  })

  it('offers onboarding once a Charter is chosen', async () => {
    gw.backend.player.state.charter = 'MEDIATOR'
    const { wrapper } = await mountView(AccountView, '/account')
    expect(wrapper.text()).toContain('Mediator')
    expect(wrapper.find('button.button--small').text()).toBe('Get my starters')
  })

  it('does not start onboarding without a rules version from Player', async () => {
    gw.backend.player.state.charter = 'DROVER'
    delete gw.backend.player.state.rulesVersion
    const { wrapper } = await mountView(AccountView, '/account')

    expect(wrapper.text()).toContain('Starter setup is pending until Player provides the current rules version.')
    expect(wrapper.find('button.button--small').exists()).toBe(false)
  })
})
