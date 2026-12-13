import { ApiError, type ApiClient } from './client'
import type { CollectionEntry, OwnedMonster, Species, Team, TeamUpdate } from './types'

const PAGE_SIZE = 100

interface Page<T> {
  items: T[]
  nextCursor: string | null
}

async function readAllPages<T>(
  client: ApiClient,
  path: string,
  signal: AbortSignal | undefined,
): Promise<T[]> {
  const items: T[] = []
  const seenCursors = new Set<string>()
  let cursor: string | undefined

  do {
    const response = await client.request<Page<T>>(path, {
      query: { limit: PAGE_SIZE, cursor },
      signal,
    })
    items.push(...response.data.items)
    const nextCursor = response.data.nextCursor
    if (nextCursor && seenCursors.has(nextCursor)) {
      throw new Error('The Gateway returned a repeated pagination cursor.')
    }
    if (nextCursor) seenCursors.add(nextCursor)
    cursor = nextCursor ?? undefined
  } while (cursor)

  return items
}

/** Collection operations from the Gateway contract (owner: Collection Service). */
export function createCollectionApi(client: ApiClient) {
  return {
    listSpecies(signal?: AbortSignal): Promise<Species[]> {
      return readAllPages<Species>(client, '/api/v1/species', signal)
    },

    async listSelfCollection(signal?: AbortSignal): Promise<CollectionEntry[]> {
      const response = await client.request<{ items: OwnedMonster[] }>('/api/v1/collection/me', { signal })
      return response.data.items.map((entry) => ({
        monsterId: entry.monsterId, speciesId: entry.species.speciesId, bond: entry.bond,
      }))
    },

    async listTeams(signal?: AbortSignal): Promise<Team[]> {
      const response = await client.request<{ items: Team[] }>('/api/v1/teams', { signal })
      return response.data.items
    },

    async createTeam(update: TeamUpdate): Promise<Team> {
      const response = await client.request<Team>('/api/v1/teams', {
        method: 'POST', body: update, idempotencyKey: crypto.randomUUID(),
      })
      return response.data
    },

    async deleteTeam(teamId: string): Promise<void> {
      const response = await client.request<void>(`/api/v1/teams/${encodeURIComponent(teamId)}`, { method: 'DELETE' })
      if (response.status !== 204) {
        throw new ApiError({ status: response.status, code: 'BAD_RESPONSE', retryable: false,
          correlationId: response.correlationId, message: 'The server did not confirm team deletion.' })
      }
    },

    async updateTeam(teamId: string, update: TeamUpdate): Promise<Team> {
      const response = await client.request<Team>(`/api/v1/teams/${encodeURIComponent(teamId)}`, {
        method: 'PUT', body: update,
      })
      return response.data
    },
  }
}

export type CollectionApi = ReturnType<typeof createCollectionApi>
