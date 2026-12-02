import { flushPromises } from '@vue/test-utils'
import AccountView from '@/views/AccountView.vue'
import CharterView from '@/views/CharterView.vue'
import CollectionView from '@/views/CollectionView.vue'
import TeamView from '@/views/TeamView.vue'
import { GATEWAY, mountView, useMockGateway } from '@/test/harness'

/**
 * TR-05: the frontend may call the backend only through the HTTPS Gateway.
 * Every request made while using the account screens must go to the Gateway
 * origin under /api/v1/, never to an internal service or /internal/ route.
 */
describe('Gateway-only network access', () => {
  const gw = useMockGateway()

  it('sends every core-slice request to https://localhost:8443/api/v1/', async () => {
    const account = await mountView(AccountView, '/account')
    account.wrapper.unmount()

    const charter = await mountView(CharterView, '/account/charter')
    await charter.wrapper.find('input[value="WAYFINDER"]').setValue(true)
    await charter.wrapper.find('input[type="checkbox"]').setValue(true)
    await charter.wrapper.find('form').trigger('submit')
    await flushPromises()
    charter.wrapper.unmount()

    const collection = await mountView(CollectionView, '/collection')
    collection.wrapper.unmount()

    const team = await mountView(TeamView, '/team')
    team.wrapper.unmount()

    expect(gw.requests.length).toBeGreaterThanOrEqual(4)
    for (const r of gw.requests) {
      const url = new URL(r.url)
      expect(url.origin).toBe(GATEWAY)
      expect(url.pathname.startsWith('/api/v1/')).toBe(true)
      expect(url.protocol).toBe('https:')
    }
    expect(gw.requests.map((r) => new URL(r.url).pathname)).toEqual(
      expect.arrayContaining([
        '/api/v1/species',
        '/api/v1/collection/me',
        '/api/v1/teams/me',
      ]),
    )
  })
})
