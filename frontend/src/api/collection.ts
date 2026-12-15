import type { ApiClient } from './client'
import type { CollectionEntry, Species, Team, TeamUpdate } from './types'

const PAGE_SIZE = 100

interface CollectionMonster {
  species: Pick<Species, 'speciesId'>
  bond: number
}

interface CollectionTeam extends Omit<Team, 'teamVersion' | 'orderedSpeciesIds'> {
  teamVersion: number
  members: { speciesId: string }[]
}

function teamFromCollection(team: Team | CollectionTeam): Team {
  if ('orderedSpeciesIds' in team) return team
  return {
    teamVersion: String(team.teamVersion),
    orderedSpeciesIds: team.members.map((member) => member.speciesId),
    rulesVersion: team.rulesVersion,
    valid: team.valid,
    validationCodes: team.validationCodes,
  }
}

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
export function createCollectionApi(client: ApiClient, teamFormat: 'gateway' | 'collection' = 'gateway') {
  return {
    listSpecies(signal?: AbortSignal): Promise<Species[]> {
      return readAllPages<Species>(client, '/api/v1/species', signal)
    },

    async listSelfCollection(signal?: AbortSignal): Promise<Pick<CollectionEntry, 'speciesId' | 'bond'>[]> {
      const entries = await readAllPages<CollectionEntry | CollectionMonster>(client, '/api/v1/collection/me', signal)
      return entries.map((entry) => 'species' in entry
        ? { speciesId: entry.species.speciesId, bond: entry.bond }
        : entry)
    },

    async getSelfTeam(signal?: AbortSignal): Promise<Team> {
      const response = await client.request<Team | CollectionTeam>('/api/v1/teams/me', { signal })
      return teamFromCollection(response.data)
    },

    async replaceSelfTeam(update: TeamUpdate): Promise<Team> {
      const response = await client.request<Team | CollectionTeam>('/api/v1/teams/me', {
        method: 'PUT',
        body: teamFormat === 'gateway' ? update : {
          expectedTeamVersion: Number(update.expectedTeamVersion ?? 0),
          speciesIds: update.orderedSpeciesIds,
        },
      })
      return teamFromCollection(response.data)
    },
  }
}

export type CollectionApi = ReturnType<typeof createCollectionApi>
