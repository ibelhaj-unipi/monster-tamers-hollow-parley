import { shallowRef } from 'vue'
import {
  InMemoryWebStorage,
  UserManager,
  WebStorageStateStore,
  type User,
} from 'oidc-client-ts'
import type { AuthService, AuthUser } from './auth'

/**
 * Keycloak sign-in via Authorization Code + PKCE (S256), per ADR-0001 section 7.
 * - Tokens live in memory only (never localStorage/sessionStorage).
 * - Only the short-lived login handshake state (PKCE verifier, `state`) uses
 *   sessionStorage, because it must survive the redirect to Keycloak and back.
 * - After a page reload, `restore()` tries a silent sign-in against the
 *   Keycloak session cookie instead of reading stored tokens.
 */
export function createOidcAuth(options: { authority: string; clientId: string }): AuthService {
  const origin = window.location.origin
  const manager = new UserManager({
    authority: options.authority,
    client_id: options.clientId,
    redirect_uri: `${origin}/auth/callback`,
    silent_redirect_uri: `${origin}/auth/silent`,
    post_logout_redirect_uri: `${origin}/`,
    response_type: 'code',
    scope: 'openid profile',
    userStore: new WebStorageStateStore({ store: new InMemoryWebStorage() }),
    stateStore: new WebStorageStateStore({ store: window.sessionStorage }),
    automaticSilentRenew: true,
    loadUserInfo: false,
  })

  const user = shallowRef<AuthUser | null>(null)

  function setUser(u: User | null) {
    if (!u || u.expired) {
      user.value = null
      return
    }
    const profile = u.profile
    user.value = { name: profile.preferred_username ?? profile.name ?? 'Player' }
  }

  manager.events.addUserLoaded(setUser)
  manager.events.addUserUnloaded(() => setUser(null))
  manager.events.addSilentRenewError(() => setUser(null))
  manager.events.addAccessTokenExpired(() => setUser(null))

  return {
    user,
    async getAccessToken() {
      const u = await manager.getUser()
      return u && !u.expired ? u.access_token : null
    },
    async restore() {
      try {
        setUser(await manager.signinSilent())
      } catch {
        setUser(null)
      }
    },
    async signIn(returnTo = '/account') {
      await manager.signinRedirect({ state: { returnTo } })
    },
    async register(returnTo = '/account') {
      await manager.signinRedirect({ state: { returnTo }, prompt: 'create' })
    },
    async completeSignIn() {
      const u = await manager.signinRedirectCallback()
      setUser(u)
      const state = u.state as { returnTo?: unknown } | undefined
      const returnTo = typeof state?.returnTo === 'string' ? state.returnTo : '/account'
      // Only ever continue to a path inside this app.
      return returnTo.startsWith('/') && !returnTo.startsWith('//') ? returnTo : '/account'
    },
    async completeSilentSignIn() {
      await manager.signinSilentCallback()
    },
    async signOut() {
      await manager.signoutRedirect()
    },
  }
}
