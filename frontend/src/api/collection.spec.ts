import { createApiClient } from './client'
import { createCollectionApi } from './collection'

const GATEWAY = 'https://localhost:8443'

function jsonResponse(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  })
}

describe('Collection API', () => {
  it('reads all species pages through the Gateway', async () => {
    const fetchImpl = vi.fn<typeof fetch>(async (input) => {
      const url = new URL(String(input))
      if (url.searchParams.get('cursor') === 'next-page') {
        return jsonResponse({ items: [], nextCursor: null })
      }
      return jsonResponse({ items: [], nextCursor: 'next-page' })
    })
    const api = createCollectionApi(
      createApiClient({
        gatewayOrigin: GATEWAY,
        tokens: { getAccessToken: async () => 'access-token' },
        fetchImpl,
      }),
    )

    await api.listSpecies()

    expect(fetchImpl).toHaveBeenCalledTimes(2)
    expect(new URL(String(fetchImpl.mock.calls[0]![0])).href).toBe(
      `${GATEWAY}/api/v1/species?limit=100`,
    )
    expect(new URL(String(fetchImpl.mock.calls[1]![0])).href).toBe(
      `${GATEWAY}/api/v1/species?limit=100&cursor=next-page`,
    )
  })

  it('saves the ordered team with its server version and rules version', async () => {
    const fetchImpl = vi.fn<typeof fetch>(async () =>
      jsonResponse({
        teamVersion: '2',
        orderedSpeciesIds: ['7d4f6a2e-1c3b-4f5a-9e8d-2b6c0a1f3e47'],
        valid: true,
        validationCodes: [],
        rulesVersion: 'rules-2',
      }),
    )
    const api = createCollectionApi(
      createApiClient({
        gatewayOrigin: GATEWAY,
        tokens: { getAccessToken: async () => 'access-token' },
        fetchImpl,
      }),
    )

    await api.replaceSelfTeam({
      expectedTeamVersion: '1',
      orderedSpeciesIds: ['7d4f6a2e-1c3b-4f5a-9e8d-2b6c0a1f3e47'],
      rulesVersion: 'rules-2',
    })

    const [input, init] = fetchImpl.mock.calls[0]!
    expect(String(input)).toBe(`${GATEWAY}/api/v1/teams/me`)
    expect(init?.method).toBe('PUT')
    expect(JSON.parse(String(init?.body))).toEqual({
      expectedTeamVersion: '1',
      orderedSpeciesIds: ['7d4f6a2e-1c3b-4f5a-9e8d-2b6c0a1f3e47'],
      rulesVersion: 'rules-2',
    })
  })

  it('adapts Collection payloads forwarded by the live Gateway', async () => {
    const speciesId = '7d4f6a2e-1c3b-4f5a-9e8d-2b6c0a1f3e47'
    const fetchImpl = vi.fn<typeof fetch>(async (input) =>
      String(input).includes('/collection/me')
        ? jsonResponse({ items: [{ species: { speciesId }, bond: 1 }] })
        : jsonResponse({
            teamVersion: 1, members: [{ speciesId }], valid: true,
            validationCodes: [], rulesVersion: 'v1.0',
          }),
    )
    const api = createCollectionApi(createApiClient({
      gatewayOrigin: GATEWAY,
      tokens: { getAccessToken: async () => 'access-token' },
      fetchImpl,
    }), 'collection')
    await expect(api.listSelfCollection()).resolves.toEqual([{ speciesId, bond: 1 }])
    const team = await api.replaceSelfTeam({
      expectedTeamVersion: null, orderedSpeciesIds: [speciesId], rulesVersion: 'v1.0',
    })
    expect(JSON.parse(String(fetchImpl.mock.calls[1]![1]?.body))).toEqual({
      expectedTeamVersion: 0, speciesIds: [speciesId],
    })
    expect(team).toEqual({
      teamVersion: '1', orderedSpeciesIds: [speciesId], valid: true,
      validationCodes: [], rulesVersion: 'v1.0',
    })
  })

})
