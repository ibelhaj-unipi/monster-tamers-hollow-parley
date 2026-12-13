import { flushPromises } from '@vue/test-utils'
import { http, HttpResponse } from 'msw'
import CollectionView from './CollectionView.vue'
import TeamView from './TeamView.vue'
import { GATEWAY, mountView, useMockGateway } from '@/test/harness'

const speciesId = '7d4f6a2e-1c3b-4f5a-9e8d-2b6c0a1f3e47'
const species = {
  speciesId,
  speciesVersion: '1',
  name: 'Test Species',
  imageUrl: '/media/species/test.png',
  baseAttributes: { force: 1, cunning: 2, empathy: 3 },
  habitat: 'CANOPY',
  trait: { kind: 'STEADFAST', axis: null },
  rarity: 'COMMON',
}
const monsterId = '13c11e3d-96c9-4ad9-848b-4b931e017204'
const teamId = '28c11e3d-96c9-4ad9-848b-4b931e017204'
const collectionEntry = { monsterId, species, bond: 2, nickname: null, obtainedAt: '2026-12-12T00:00:00Z' }

describe('core gameplay views', () => {
  const gw = useMockGateway()

  it('displays owned entries joined to the Gateway species catalogue', async () => {
    gw.server.use(
      http.get(`${GATEWAY}/api/v1/species`, () =>
        HttpResponse.json({ items: [species], nextCursor: null }),
      ),
      http.get(`${GATEWAY}/api/v1/collection/me`, () =>
        HttpResponse.json({ items: [collectionEntry], nextCursor: null }),
      ),
    )

    const { wrapper } = await mountView(CollectionView, '/collection')

    expect(wrapper.text()).toContain('Test Species')
    expect(wrapper.text()).toContain('Bond 2')
    expect(wrapper.get('a[href="/team"]').text()).toBe('Manage my team')
  })

  it('creates a named team using owned monster IDs, then updates that exact team', async () => {
    const writes: { method: string; url: string; body: unknown }[] = []
    const savedTeam = { teamId, name: 'Canopy', monsterIds: [monsterId], teamVersion: 1,
      valid: true, validationCodes: [], rulesVersion: 'v1.0', createdAt: '2026-12-12T00:00:00Z', updatedAt: '2026-12-12T00:00:00Z' }
    gw.server.use(
      http.get(`${GATEWAY}/api/v1/species`, () => HttpResponse.json({ items: [species], nextCursor: null })),
      http.get(`${GATEWAY}/api/v1/collection/me`, () => HttpResponse.json({ items: [collectionEntry], nextCursor: null })),
      http.get(`${GATEWAY}/api/v1/teams`, () => HttpResponse.json({ items: [] })),
      http.post(`${GATEWAY}/api/v1/teams`, async ({ request }) => {
        writes.push({ method: request.method, url: request.url, body: await request.json() })
        return HttpResponse.json(savedTeam, { status: 201 })
      }),
      http.put(`${GATEWAY}/api/v1/teams/${teamId}`, async ({ request }) => {
        const body = await request.json() as { name: string; monsterIds: string[] }
        writes.push({ method: request.method, url: request.url, body })
        return HttpResponse.json({ ...savedTeam, ...body, teamVersion: 2 })
      }),
    )
    const { wrapper } = await mountView(TeamView, '/team')
    await wrapper.get('#team-name').setValue('Canopy')
    await wrapper.get('#team-species').setValue(monsterId)
    await wrapper.get('form').trigger('submit')
    const save = () => wrapper.findAll('button').find((b) => b.text().includes('Save team'))!
    await save().trigger('click')
    await flushPromises()
    expect(writes[0]).toEqual({ method: 'POST', url: `${GATEWAY}/api/v1/teams`,
      body: { name: 'Canopy', monsterIds: [monsterId] } })
    expect(wrapper.text()).toContain('Server validation: Valid')
    await wrapper.get('#team-name').setValue('Evening')
    await save().trigger('click')
    await flushPromises()
    expect(writes[1]).toEqual({ method: 'PUT', url: `${GATEWAY}/api/v1/teams/${teamId}`,
      body: { name: 'Evening', monsterIds: [monsterId] } })
  })

  it('requires a name and a member before creating a team', async () => {
    gw.server.use(
      http.get(`${GATEWAY}/api/v1/species`, () => HttpResponse.json({ items: [], nextCursor: null })),
      http.get(`${GATEWAY}/api/v1/collection/me`, () => HttpResponse.json({ items: [], nextCursor: null })),
      http.get(`${GATEWAY}/api/v1/teams`, () => HttpResponse.json({ items: [] })),
    )
    const { wrapper } = await mountView(TeamView, '/team')
    await wrapper.get('#team-name').setValue('Empty')
    expect(wrapper.findAll('button').find((b) => b.text().includes('Save team'))!.attributes('disabled')).toBeDefined()
    expect(gw.requests.some((r) => r.method === 'POST' && r.url.endsWith('/teams'))).toBe(false)
  })
  it('updates the chosen team and keeps the draft on a server conflict', async () => {
    const otherId = '39c11e3d-96c9-4ad9-848b-4b931e017204'
    const saved = { monsterIds: [monsterId], teamVersion: 1, valid: true,
      validationCodes: [], rulesVersion: 'v1.0', createdAt: '2026-12-12T00:00:00Z', updatedAt: '2026-12-12T00:00:00Z' }
    let target = ''
    gw.server.use(
      http.get(`${GATEWAY}/api/v1/species`, () => HttpResponse.json({ items: [species], nextCursor: null })),
      http.get(`${GATEWAY}/api/v1/collection/me`, () => HttpResponse.json({ items: [collectionEntry], nextCursor: null })),
      http.get(`${GATEWAY}/api/v1/teams`, () => HttpResponse.json({ items: [
        { ...saved, teamId, name: 'First' }, { ...saved, teamId: otherId, name: 'Second' },
      ] })),
      http.put(`${GATEWAY}/api/v1/teams/${otherId}`, ({ request }) => {
        target = request.url
        return HttpResponse.json({ code: 'KEY_CONFLICT', message: 'Team changed. Reload it.',
          retryable: false, correlationId: 'team-conflict' }, { status: 409 })
      }),
    )
    const { wrapper } = await mountView(TeamView, '/team')
    await wrapper.get('#saved-team').setValue(otherId)
    await wrapper.get('#team-name').setValue('Draft')
    await wrapper.findAll('button').find((b) => b.text().includes('Save team'))!.trigger('click')
    await flushPromises()
    expect(target).toBe(`${GATEWAY}/api/v1/teams/${otherId}`)
    expect((wrapper.get('#team-name').element as HTMLInputElement).value).toBe('Draft')
    expect(wrapper.text()).toContain('Team changed. Reload it.')
    expect(wrapper.text()).toContain('Reload the latest team')
  })

  it.each([204, 403])('confirms deletion and preserves server authority for HTTP %s', async (status) => {
    const saved = { teamId, name: 'Canopy', monsterIds: [monsterId], teamVersion: 1,
      valid: true, validationCodes: [], rulesVersion: 'v1.0',
      createdAt: '2026-12-12T00:00:00Z', updatedAt: '2026-12-12T00:00:00Z' }
    const deletes: string[] = []
    gw.server.use(
      http.get(`${GATEWAY}/api/v1/species`, () => HttpResponse.json({ items: [species], nextCursor: null })),
      http.get(`${GATEWAY}/api/v1/collection/me`, () => HttpResponse.json({ items: [collectionEntry] })),
      http.get(`${GATEWAY}/api/v1/teams`, () => HttpResponse.json({ items: [saved] })),
      http.delete(`${GATEWAY}/api/v1/teams/${teamId}`, ({ request }) => {
        deletes.push(request.url)
        return status === 204 ? new HttpResponse(null, { status: 204 })
          : HttpResponse.json({ code: 'FORBIDDEN', message: 'Deletion denied.', retryable: false, correlationId: 'denied' }, { status })
      }),
    )
    const confirm = vi.spyOn(window, 'confirm').mockReturnValue(false)
    const { wrapper } = await mountView(TeamView, '/team')
    const remove = () => wrapper.findAll('button').find((b) => b.text() === 'Delete team')!
    await remove().trigger('click')
    expect(deletes).toEqual([])
    confirm.mockReturnValue(true)
    await remove().trigger('click')
    await flushPromises()
    expect(deletes).toEqual([`${GATEWAY}/api/v1/teams/${teamId}`])
    if (status === 204) {
      expect(wrapper.text()).toContain('No saved team yet.')
      expect((wrapper.get('#team-name').element as HTMLInputElement).value).toBe('')
    } else {
      expect(wrapper.text()).toContain('Deletion denied.')
      expect((wrapper.get('#team-name').element as HTMLInputElement).value).toBe('Canopy')
    }
    confirm.mockRestore()
  })

})
