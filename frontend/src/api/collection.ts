import type { ApiClient } from './client'
import type { CollectionEntry, Species, Team, TeamUpdate } from './types'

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

    listSelfCollection(signal?: AbortSignal): Promise<CollectionEntry[]> {
      return readAllPages<CollectionEntry>(client, '/api/v1/collection/me', signal)
    },

    async getSelfTeam(signal?: AbortSignal): Promise<Team> {
      const response = await client.request<Team>('/api/v1/teams/me', { signal })
      return response.data
    },

    async replaceSelfTeam(update: TeamUpdate): Promise<Team> {
      const response = await client.request<Team>('/api/v1/teams/me', {
        method: 'PUT',
        body: update,
      })
      return response.data
    },
  }
}

export type CollectionApi = ReturnType<typeof createCollectionApi>
