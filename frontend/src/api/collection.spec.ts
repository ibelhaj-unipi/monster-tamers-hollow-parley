import { createApiClient } from './client'
import { createCollectionApi } from './collection'

const GATEWAY = 'https://localhost:8443'
const monsterId = '13c11e3d-96c9-4ad9-848b-4b931e017204'
const speciesId = '7d4f6a2e-1c3b-4f5a-9e8d-2b6c0a1f3e47'
const teamId = '28c11e3d-96c9-4ad9-848b-4b931e017204'
const team = { teamId, name: 'Canopy', monsterIds: [monsterId], teamVersion: 2,
  valid: true, validationCodes: [], rulesVersion: 'v1.0' }
function response(body: unknown) {
  return new Response(JSON.stringify(body), { headers: { 'Content-Type': 'application/json' } })
}
function setup(fetchImpl: typeof fetch) {
  return createCollectionApi(createApiClient({ gatewayOrigin: GATEWAY,
    tokens: { getAccessToken: async () => 'access-token' }, fetchImpl }))
}
describe('Collection API', () => {
  it('reads all species pages through the Gateway', async () => {
    const fetchImpl = vi.fn<typeof fetch>(async (input) => response({ items: [],
      nextCursor: new URL(String(input)).searchParams.has('cursor') ? null : 'next-page' }))
    await setup(fetchImpl).listSpecies()
    expect(fetchImpl).toHaveBeenCalledTimes(2)
    expect(String(fetchImpl.mock.calls[0]![0])).toBe(`${GATEWAY}/api/v1/species?limit=100`)
    expect(String(fetchImpl.mock.calls[1]![0])).toBe(`${GATEWAY}/api/v1/species?limit=100&cursor=next-page`)
  })
  it('preserves owned monster IDs separately from species IDs', async () => {
    const api = setup(async () => response({ items: [{ monsterId, species: { speciesId }, bond: 1 }] }))
    await expect(api.listSelfCollection()).resolves.toEqual([{ monsterId, speciesId, bond: 1 }])
  })
  it('lists, creates and updates named teams without legacy fields', async () => {
    const fetchImpl = vi.fn<typeof fetch>(async (_input, init) =>
      response(init?.method !== 'GET' ? team : { items: [team] }))
    const api = setup(fetchImpl)
    await expect(api.listTeams()).resolves.toEqual([team])
    const update = { name: 'Canopy', monsterIds: [monsterId] }
    await expect(api.createTeam(update)).resolves.toEqual(team)
    await expect(api.updateTeam(teamId, update)).resolves.toEqual(team)
    expect(fetchImpl.mock.calls.map(([url]) => String(url))).toEqual([
      `${GATEWAY}/api/v1/teams`, `${GATEWAY}/api/v1/teams`, `${GATEWAY}/api/v1/teams/${teamId}`,
    ])
    expect(fetchImpl.mock.calls[1]![1]?.method).toBe('POST')
    expect(fetchImpl.mock.calls[2]![1]?.method).toBe('PUT')
    for (const [, init] of fetchImpl.mock.calls.slice(1)) expect(JSON.parse(String(init?.body))).toEqual(update)
  })
  it('deletes only the selected team and expects no JSON body', async () => {
    const fetchImpl = vi.fn<typeof fetch>(async () => new Response(null, { status: 204 }))
    await expect(setup(fetchImpl).deleteTeam(teamId)).resolves.toBeUndefined()
    expect(String(fetchImpl.mock.calls[0]![0])).toBe(`${GATEWAY}/api/v1/teams/${teamId}`)
    expect(fetchImpl.mock.calls[0]![1]?.method).toBe('DELETE')
    expect(fetchImpl.mock.calls[0]![1]?.body).toBeUndefined()
  })

  it('does not treat an undocumented success response as committed deletion', async () => {
    await expect(setup(async () => response({ accepted: true })).deleteTeam(teamId))
      .rejects.toMatchObject({ status: 200, code: 'BAD_RESPONSE' })
  })

})
