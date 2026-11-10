import { flushPromises } from '@vue/test-utils'
import CharterView from './CharterView.vue'
import { mountView, useMockGateway } from '@/test/harness'

describe('CharterView', () => {
  const gw = useMockGateway()

  it('requires a choice and the confirmation before saving', async () => {
    const { wrapper } = await mountView(CharterView, '/account/charter')
    const submit = () => wrapper.get('button[type="submit"]')

    expect(submit().attributes('disabled')).toBeDefined()
    await wrapper.find('input[value="DROVER"]').setValue(true)
    expect(submit().attributes('disabled')).toBeDefined()
    await wrapper.find('input[type="checkbox"]').setValue(true)
    expect(submit().attributes('disabled')).toBeUndefined()
  })

  it('saves the Charter and returns to the account page', async () => {
    const { wrapper, router } = await mountView(CharterView, '/account/charter')
    await wrapper.find('input[value="WAYFINDER"]').setValue(true)
    await wrapper.find('input[type="checkbox"]').setValue(true)
    await wrapper.get('form').trigger('submit')
    await flushPromises()

    const put = gw.requests.find((r) => r.method === 'PUT')
    expect(put && new URL(put.url).pathname).toBe('/api/v1/players/me/charter')
    expect(gw.backend.player.state.charter).toBe('WAYFINDER')
    // The account page is lazy-loaded, so navigation finishes asynchronously.
    await vi.waitFor(() => expect(router.currentRoute.value.path).toBe('/account'))
  })

  it('shows the committed choice when a different Charter was already chosen elsewhere', async () => {
    const { wrapper } = await mountView(CharterView, '/account/charter')
    // Another tab chooses first.
    gw.backend.player.state.charter = 'MEDIATOR'

    await wrapper.find('input[value="DROVER"]').setValue(true)
    await wrapper.find('input[type="checkbox"]').setValue(true)
    await wrapper.get('form').trigger('submit')
    await flushPromises()

    expect(gw.backend.player.state.charter).toBe('MEDIATOR')
    expect(wrapper.text()).toContain('Your Charter is Mediator')
    expect(wrapper.find('form').exists()).toBe(false)
  })

  it('does not offer a choice when the Charter is already set', async () => {
    gw.backend.player.state.charter = 'DROVER'
    const { wrapper } = await mountView(CharterView, '/account/charter')
    expect(wrapper.text()).toContain('Your Charter is Drover')
    expect(wrapper.find('form').exists()).toBe(false)
  })
})
