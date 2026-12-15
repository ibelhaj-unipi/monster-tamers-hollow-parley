import { shallowRef, type ShallowRef } from 'vue'
import type { TokenSource } from '@/api/client'

export interface AuthUser {
  /** Display name from the token, for the header only. Never used for authorization. */
  name: string
}

/**
 * Sign-in for the browser. The browser never decides what a player may do:
 * it only obtains a token and sends it to the Gateway (ADR-0001 section 7).
 */
export interface AuthService extends TokenSource {
  readonly user: ShallowRef<AuthUser | null>
  /** Restore a session after a reload without user interaction, if Keycloak still has one. */
  restore(): Promise<void>
  signIn(returnTo?: string): Promise<void>
  /** Opens Keycloak's registration page (US-01). */
  register(returnTo?: string): Promise<void>
  /** Completes the redirect back from Keycloak; returns the path to continue to. */
  completeSignIn(): Promise<string>
  completeSilentSignIn(): Promise<void>
  signOut(): Promise<void>
}

/** Local stand-in used by `npm run dev:mock` and tests. Not compiled into real-mode behaviour. */
export function createMockAuth(): AuthService {
  const user = shallowRef<AuthUser | null>(null)
  let pendingReturn = '/account'
  return {
    user,
    async getAccessToken() {
      return user.value ? 'mock-access-token' : null
    },
    async restore() {},
    async signIn(returnTo = '/account') {
      pendingReturn = returnTo
      user.value = { name: 'Mock Player' }
    },
    async register(returnTo = '/account') {
      pendingReturn = returnTo
      user.value = { name: 'New Mock Player' }
    },
    async completeSignIn() {
      return pendingReturn
    },
    async completeSilentSignIn() {},
    async signOut() {
      user.value = null
    },
  }
}
