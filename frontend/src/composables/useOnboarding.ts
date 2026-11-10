import { onScopeDispose, ref, shallowRef } from 'vue'
import { ApiError, newIdempotencyKey } from '@/api/client'
import type { PlayerState } from '@/api/types'
import { useServices } from '@/services'
import { toApiError } from './useAccount'

/**
 * PROVISIONAL: used only if Player doesn't report `rulesVersion` yet (not
 * implemented upstream). Remove once the rules/policy-version contract is agreed.
 */
export const FALLBACK_RULES_VERSION = 'v1.0'

export interface OnboardingOptions {
  pollIntervalMs?: number
  maxPolls?: number
}

/**
 * Starts onboarding and polls Player state until it reports READY.
 * One Idempotency-Key is kept for the whole user action, so pressing
 * "Try again" after a failure never starts onboarding twice.
 */
export function useOnboarding(onState: (s: PlayerState) => void, options: OnboardingOptions = {}) {
  const { player } = useServices()
  const pollIntervalMs = options.pollIntervalMs ?? 2000
  const maxPolls = options.maxPolls ?? 30

  const busy = ref(false)
  const error = shallowRef<ApiError | null>(null)
  const timedOut = ref(false)
  let actionKey: string | null = null
  let timer: ReturnType<typeof setTimeout> | null = null
  let disposed = false

  function stopPolling() {
    if (timer) clearTimeout(timer)
    timer = null
  }

  function poll(remaining: number) {
    if (disposed) return
    if (remaining <= 0) {
      busy.value = false
      timedOut.value = true
      return
    }
    timer = setTimeout(async () => {
      try {
        const s = await player.getState()
        onState(s)
        if (s.onboardingStatus === 'READY') {
          busy.value = false
          actionKey = null
          return
        }
        poll(remaining - 1)
      } catch (e) {
        busy.value = false
        error.value = toApiError(e)
      }
    }, pollIntervalMs)
  }

  async function start(current: PlayerState): Promise<void> {
    if (busy.value) return
    busy.value = true
    error.value = null
    timedOut.value = false
    actionKey ??= newIdempotencyKey()
    try {
      const ack = await player.startOnboarding(current.rulesVersion ?? FALLBACK_RULES_VERSION, actionKey)
      if (ack.status === 'READY') {
        onState(await player.getState())
        busy.value = false
        actionKey = null
        return
      }
      onState({ ...current, onboardingStatus: 'PENDING' })
      poll(maxPolls)
    } catch (e) {
      busy.value = false
      error.value = toApiError(e)
    }
  }

  /** Resume polling when the page is opened while onboarding is already pending. */
  function watchPending(): void {
    if (busy.value) return
    busy.value = true
    timedOut.value = false
    poll(maxPolls)
  }

  onScopeDispose(() => {
    disposed = true
    stopPolling()
  })

  return { busy, error, timedOut, start, watchPending }
}
