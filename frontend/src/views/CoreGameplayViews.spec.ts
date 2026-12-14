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
  trait: { kind: 'STEADFAST' },
  rarity: 'COMMON',
}
const collectionEntry = { speciesId, speciesVersion: '1', bond: 2, entryVersion: '1' }

describe('core gameplay views', () => {
  const gw = useMockGateway()

  it('restores the saved starter order with Quillwick leading after reopening My team', async () => {
    const starters = ['Mossgrum', 'Quillwick', 'Glimmoth'].map((name, index) => ({
      ...species, name, speciesId: speciesId.slice(0, -1) + index,
    }))
    const owned = starters.map(({ speciesId }) => ({ ...collectionEntry, speciesId, bond: 1 }))
    const order = [starters[1]!, starters[0]!, starters[2]!]
    const team = {
      teamVersion: '1', rulesVersion: '1', valid: true, validationCodes: [],
      orderedSpeciesIds: [] as string[],
    }
    const api = `${GATEWAY}/api/v1`
    gw.server.use(
      http.get(`${api}/species`, () => HttpResponse.json({ items: starters, nextCursor: null })),
      http.get(`${api}/collection/me`, () => HttpResponse.json({ items: owned, nextCursor: null })),
      http.get(`${api}/teams/me`, () => HttpResponse.json(team)),
      http.put(`${api}/teams/me`, async ({ request }) => {
        const body = await request.json() as { orderedSpeciesIds: string[] }
        team.orderedSpeciesIds = body.orderedSpeciesIds
        team.teamVersion = '2'
        return HttpResponse.json(team)
      }),
    )
    const collection = await mountView(CollectionView, '/collection')
    for (const starter of starters) expect(collection.wrapper.text()).toContain(starter.name)
    expect(collection.wrapper.text().match(/Bond 1/g)).toHaveLength(3)
    collection.wrapper.unmount()

    const { wrapper } = await mountView(TeamView, '/team')
    for (const starter of order) {
      await wrapper.get('#team-species').setValue(starter.speciesId)
      await wrapper.get('form').trigger('submit')
    }
    await wrapper.findAll('button').find((button) => button.text().includes('Save team'))!.trigger('click')
    await flushPromises()
    expect(team.orderedSpeciesIds).toEqual(order.map((starter) => starter.speciesId))
    wrapper.unmount()

    const reopened = await mountView(TeamView, '/team')
    const rows = reopened.wrapper.findAll('ol li')
    expect(rows).toHaveLength(3)
    expect(rows[0]!.text()).toContain('Lead')
    order.forEach((starter, index) => expect(rows[index]!.text()).toContain(starter.name))
    expect(reopened.wrapper.text()).toContain('Server validation: Valid')
  })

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

  it('saves only the ordered owned IDs and displays server team validation', async () => {
    gw.backend.player.state.rulesVersion = 'contract-rules-2'
    let update: unknown
    const savedTeam = {
      teamVersion: '1',
      orderedSpeciesIds: [speciesId],
      valid: true,
      validationCodes: [],
      rulesVersion: 'contract-rules-2',
    }

    gw.server.use(
      http.get(`${GATEWAY}/api/v1/species`, () =>
        HttpResponse.json({ items: [species], nextCursor: null }),
      ),
      http.get(`${GATEWAY}/api/v1/collection/me`, () =>
        HttpResponse.json({ items: [collectionEntry], nextCursor: null }),
      ),
      http.get(`${GATEWAY}/api/v1/teams/me`, () =>
        HttpResponse.json(
          { code: 'RESOURCE_NOT_FOUND', message: 'Not found.', retryable: false, correlationId: 'missing-team' },
          { status: 404 },
        ),
      ),
      http.put(`${GATEWAY}/api/v1/teams/me`, async ({ request }) => {
        update = await request.json()
        return HttpResponse.json(savedTeam)
      }),
    )

    const { wrapper } = await mountView(TeamView, '/team')
    await wrapper.get('#team-species').setValue(speciesId)
    await wrapper.get('form').trigger('submit')
    await wrapper.findAll('button').find((button) => button.text().includes('Save team'))!.trigger('click')
    await flushPromises()

    expect(update).toEqual({
      expectedTeamVersion: null,
      orderedSpeciesIds: [speciesId],
      rulesVersion: 'contract-rules-2',
    })
    expect(wrapper.text()).toContain('Server validation: Valid')
  })
})
