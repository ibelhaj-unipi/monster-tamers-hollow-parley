import { flushPromises } from '@vue/test-utils'
import AccountView from '@/views/AccountView.vue'
import CharterView from '@/views/CharterView.vue'
import { GATEWAY, mountView, useMockGateway } from '@/test/harness'

/**
 * TR-05: the frontend may call the backend only through the HTTPS Gateway.
 * Every request made while using the account screens must go to the Gateway
 * origin under /api/v1/, never to an internal service or /internal/ route.
 */
describe('Gateway-only network access', () => {
  const gw = useMockGateway()

  it('sends every account and Charter request to https://localhost:8443/api/v1/', async () => {
    const account = await mountView(AccountView, '/account')
    account.wrapper.unmount()

    const charter = await mountView(CharterView, '/account/charter')
    await charter.wrapper.find('input[value="WAYFINDER"]').setValue(true)
    await charter.wrapper.find('input[type="checkbox"]').setValue(true)
    await charter.wrapper.find('form').trigger('submit')
    await flushPromises()

    expect(gw.requests.length).toBeGreaterThanOrEqual(4)
    for (const r of gw.requests) {
      const url = new URL(r.url)
      expect(url.origin).toBe(GATEWAY)
      expect(url.pathname.startsWith('/api/v1/')).toBe(true)
      expect(url.protocol).toBe('https:')
    }
  })
})
