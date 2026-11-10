import type { ApiClient } from './client'
import type { Charter, OnboardingAck, PlayerProfile, PlayerState } from './types'

/** Player operations from the Gateway contract (owner: Player Service). */
export function createPlayerApi(client: ApiClient) {
  return {
    /** Creates the profile on first call, returns the existing one afterwards. */
    async provisionProfile(): Promise<PlayerProfile> {
      const res = await client.request<PlayerProfile>('/api/v1/players/me', { method: 'POST' })
      return res.data
    },

    async getState(signal?: AbortSignal): Promise<PlayerState> {
      const res = await client.request<PlayerState>('/api/v1/players/me/state', { signal })
      return res.data
    },

    /** 201 first choice, 200 same choice again, 409 CHARTER_ALREADY_SELECTED otherwise. */
    async selectCharter(charter: Charter): Promise<PlayerState> {
      const res = await client.request<PlayerState>('/api/v1/players/me/charter', {
        method: 'PUT',
        body: { charter },
      })
      return res.data
    },

    async startOnboarding(rulesVersion: string, idempotencyKey: string): Promise<OnboardingAck> {
      const res = await client.request<OnboardingAck>('/api/v1/players/me/onboarding', {
        method: 'POST',
        body: { rulesVersion },
        idempotencyKey,
      })
      return res.data
    },
  }
}

export type PlayerApi = ReturnType<typeof createPlayerApi>
