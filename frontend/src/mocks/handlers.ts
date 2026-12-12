import { http, HttpResponse } from 'msw'
import type { Charter, ErrorCode, ErrorResponse, PlayerState } from '@/api/types'

/**
 * In-browser stand-in for the Gateway's Player routes, following
 * docs/api/gateway.openapi.yaml. Used by `npm run dev:mock` and the tests.
 * It is NOT game logic: it only mimics documented responses so the UI can be
 * built before the real services exist.
 *
 * PROVISIONAL: the onboarding behaviour here (PENDING for two polls, then
 * READY; `rulesVersion` "v1.0") is a placeholder. It must be replaced once the
 * Player/Collection starter-receipt flow and the rules/policy-version contract
 * are agreed. Passing tests against this mock do not verify that flow.
 */

const CHARTERS: readonly Charter[] = ['DROVER', 'WAYFINDER', 'MEDIATOR']

interface MockPlayer {
  provisioned: boolean
  state: PlayerState
  onboardingId: string | null
  onboardingPollsUntilReady: number
}

export interface MockBackend {
  reset(): void
  readonly player: MockPlayer
}

function freshPlayer(): MockPlayer {
  return {
    provisioned: false,
    state: {
      playerId: '7d4f6a2e-1c3b-4f5a-9e8d-2b6c0a1f3e47',
      charter: null,
      standing: '0',
      rank: 1,
      progressionVersion: '1',
      appliedResultSeq: '0',
      onboardingStatus: 'NOT_STARTED',
      rulesVersion: 'v1.0',
    },
    onboardingId: null,
    onboardingPollsUntilReady: 2,
  }
}

let correlationCounter = 0
function correlationId(): string {
  correlationCounter += 1
  return `mock-${correlationCounter.toString().padStart(6, '0')}`
}

function error(status: number, code: ErrorCode, message: string, retryable = false) {
  const cid = correlationId()
  const body: ErrorResponse = { code, message, retryable, correlationId: cid }
  return HttpResponse.json(body, { status, headers: { 'X-Correlation-Id': cid } })
}

function ok<T extends object>(body: T, status = 200, extraHeaders: Record<string, string> = {}) {
  return HttpResponse.json(body, {
    status,
    headers: { 'X-Correlation-Id': correlationId(), ...extraHeaders },
  })
}

function isAuthenticated(request: Request): boolean {
  return /^Bearer \S+$/.test(request.headers.get('Authorization') ?? '')
}

async function readJsonObject(request: Request): Promise<Record<string, unknown> | null> {
  try {
    const body: unknown = await request.json()
    return typeof body === 'object' && body !== null && !Array.isArray(body)
      ? (body as Record<string, unknown>)
      : null
  } catch {
    return null
  }
}

export function createMockBackend(gatewayOrigin: string) {
  let player = freshPlayer()
  const api = (path: string) => `${gatewayOrigin}/api/v1${path}`

  const backend: MockBackend = {
    reset() {
      player = freshPlayer()
    },
    get player() {
      return player
    },
  }

  const unauthenticated = () =>
    error(401, 'UNAUTHENTICATED', 'Sign in to continue.')

  const handlers = [
    http.post(api('/players/me'), ({ request }) => {
      if (!isAuthenticated(request)) return unauthenticated()
      player.provisioned = true
      return ok({ playerId: player.state.playerId, displayName: null }, 201, {
        Location: '/api/v1/players/me',
      })
    }),

    http.get(api('/players/me/state'), ({ request }) => {
      if (!isAuthenticated(request)) return unauthenticated()
      if (!player.provisioned) return error(404, 'RESOURCE_NOT_FOUND', 'Not found.')
      if (player.state.onboardingStatus === 'PENDING') {
        player.onboardingPollsUntilReady -= 1
        if (player.onboardingPollsUntilReady <= 0) player.state.onboardingStatus = 'READY'
      }
      return ok(player.state)
    }),

    http.put(api('/players/me/charter'), async ({ request }) => {
      if (!isAuthenticated(request)) return unauthenticated()
      if (!player.provisioned) return error(404, 'RESOURCE_NOT_FOUND', 'Not found.')
      const body = await readJsonObject(request)
      const keys = body ? Object.keys(body) : []
      const charter = body?.charter
      if (
        !body ||
        keys.length !== 1 ||
        typeof charter !== 'string' ||
        !CHARTERS.includes(charter as Charter)
      ) {
        return error(400, 'INVALID_REQUEST', 'Choose one of the listed Charters.')
      }
      if (player.state.charter === charter) return ok(player.state, 200)
      if (player.state.charter !== null) {
        return error(409, 'CHARTER_ALREADY_SELECTED', 'Your Charter is already chosen and cannot change.')
      }
      player.state.charter = charter as Charter
      return ok(player.state, 201, { Location: '/api/v1/players/me/charter' })
    }),

    http.post(api('/players/me/onboarding'), async ({ request }) => {
      if (!isAuthenticated(request)) return unauthenticated()
      if (!player.provisioned) return error(404, 'RESOURCE_NOT_FOUND', 'Not found.')
      if (!request.headers.get('Idempotency-Key')) {
        return error(400, 'INVALID_REQUEST', 'Idempotency-Key header is required.')
      }
      const body = await readJsonObject(request)
      if (!body || typeof body.rulesVersion !== 'string' || Object.keys(body).length !== 1) {
        return error(400, 'INVALID_REQUEST', 'rulesVersion is required.')
      }
      if (body.rulesVersion !== player.state.rulesVersion) {
        return error(409, 'RULESET_MISMATCH', 'The game rules changed. Refresh and try again.')
      }
      if (player.state.charter === null) {
        return error(422, 'NOT_READY', 'Choose your Charter before onboarding.')
      }
      if (!player.onboardingId) {
        player.onboardingId = '3a9e5c71-8b2d-4e6f-a1c0-5d7b9f2e4a68'
        player.state.onboardingStatus = 'PENDING'
      }
      const status = player.state.onboardingStatus === 'READY' ? 'READY' : 'PENDING'
      return ok({ onboardingId: player.onboardingId, status }, 202)
    }),

    http.get(api('/teams'), ({ request }) => {
      if (!isAuthenticated(request)) return unauthenticated()
      if (!player.provisioned) return error(404, 'RESOURCE_NOT_FOUND', 'Not found.')
      return ok({ items: [] })
    }),

    // Anything else under the Gateway behaves like the real Gateway: uniform 404.
    http.all(`${gatewayOrigin}/*`, () => error(404, 'RESOURCE_NOT_FOUND', 'Not found.')),
  ]

  return { handlers, backend }
}
