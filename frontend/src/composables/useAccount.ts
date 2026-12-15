import { ref, shallowRef } from 'vue'
import { ApiError } from '@/api/client'
import type { PlayerApi } from '@/api/player'
import type { PlayerState } from '@/api/types'
import { useServices } from '@/services'

/** Profile provisioning only needs to happen once per app session. */
const provisionedSessions = new WeakSet<PlayerApi>()

/**
 * Loads the signed-in player's committed state. On the first load of a
 * session it provisions the profile (POST /players/me is safe to repeat).
 */
export function useAccount() {
  const { player, auth } = useServices()
  const state = shallowRef<PlayerState | null>(null)
  const loading = ref(false)
  const error = shallowRef<ApiError | null>(null)

  async function load(): Promise<void> {
    loading.value = true
    error.value = null
    try {
      if (!provisionedSessions.has(player)) {
        await player.provisionProfile()
        provisionedSessions.add(player)
      }
      state.value = await player.getState()
    } catch (e) {
      error.value = toApiError(e)
      if (error.value.isUnauthenticated) await auth.signOut()
    } finally {
      loading.value = false
    }
  }

  function replace(next: PlayerState): void {
    state.value = next
  }

  return { state, loading, error, load, replace }
}

export function toApiError(e: unknown): ApiError {
  if (e instanceof ApiError) return e
  return new ApiError({
    status: 0,
    code: 'BAD_RESPONSE',
    message: 'Something went wrong in the app. Please reload the page.',
    retryable: false,
    correlationId: null,
  })
}
