import type { Charter, OnboardingStatus, Rank } from '@/api/types'

/**
 * Display text only. The server stays authoritative for every rule: these
 * labels never decide what a player can do.
 *
 * TODO(review item 7 on PR #3): once Player exposes the Charter options,
 * read them from the API instead of this table.
 */
export const CHARTERS: ReadonlyArray<{ id: Charter; name: string; blurb: string }> = [
  { id: 'DROVER', name: 'Drover', blurb: 'A permanent choice.' },
  { id: 'WAYFINDER', name: 'Wayfinder', blurb: 'A permanent choice.' },
  { id: 'MEDIATOR', name: 'Mediator', blurb: 'A permanent choice.' },
]

export function charterName(id: Charter | null | undefined): string {
  return CHARTERS.find((c) => c.id === id)?.name ?? 'Not chosen yet'
}

const RANK_NAMES: Record<Rank, string> = { 1: 'Initiate', 2: 'Envoy', 3: 'Warden' }

export function rankName(rank: Rank): string {
  return RANK_NAMES[rank]
}

export function onboardingLabel(status: OnboardingStatus | undefined): string {
  switch (status) {
    case 'READY':
      return 'Ready: your starter monsters are in your collection'
    case 'PENDING':
      return 'Setting up your starter monsters…'
    case 'NOT_STARTED':
      return 'Not started'
    default:
      return 'Status not available yet'
  }
}
