import { ApiError, buildGatewayUrl, createApiClient } from './client'

const GATEWAY = 'https://localhost:8443'

function jsonResponse(body: unknown, status = 200, headers: Record<string, string> = {}) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json', ...headers },
  })
}

function clientWith(fetchImpl: typeof fetch, token: string | null = 'tok-123') {
  return createApiClient({
    gatewayOrigin: GATEWAY,
    tokens: { getAccessToken: async () => token },
    fetchImpl,
  })
}

describe('buildGatewayUrl', () => {
  it('builds Gateway API URLs with query parameters', () => {
    const url = buildGatewayUrl(GATEWAY, '/api/v1/species', { limit: 20, cursor: undefined })
    expect(url.toString()).toBe('https://localhost:8443/api/v1/species?limit=20')
  })

  it.each([
    ['an internal route', '/internal/v1/team-snapshots'],
    ['the Keycloak admin API', '/auth/admin/realms'],
    ['another origin', 'https://collection-service:8443/api/v1/species'],
    ['a protocol-relative URL', '//evil.example/api/v1/x'],
    ['a path outside /api/v1', '/health'],
  ])('refuses %s', (_label, path) => {
    expect(() => buildGatewayUrl(GATEWAY, path)).toThrow(/Refusing/)
  })
})

describe('createApiClient', () => {
  it('sends the bearer token, JSON body and Idempotency-Key, and no cookies', async () => {
    const fetchImpl = vi.fn<typeof fetch>(async () => jsonResponse({ ok: true }, 202))
    await clientWith(fetchImpl).request('/api/v1/players/me/onboarding', {
      method: 'POST',
      body: { rulesVersion: 'v1.0' },
      idempotencyKey: 'key-1',
    })

    const [url, init] = fetchImpl.mock.calls[0]!
    const headers = new Headers(init!.headers)
    expect(String(url)).toBe('https://localhost:8443/api/v1/players/me/onboarding')
    expect(init!.method).toBe('POST')
    expect(init!.credentials).toBe('omit')
    expect(headers.get('Authorization')).toBe('Bearer tok-123')
    expect(headers.get('Idempotency-Key')).toBe('key-1')
    expect(headers.get('Content-Type')).toBe('application/json')
    expect(init!.body).toBe('{"rulesVersion":"v1.0"}')
  })

  it('omits Authorization when signed out', async () => {
    const fetchImpl = vi.fn<typeof fetch>(async () => jsonResponse({}))
    await clientWith(fetchImpl, null).request('/api/v1/species')
    expect(new Headers(fetchImpl.mock.calls[0]![1]!.headers).has('Authorization')).toBe(false)
  })

  it('keeps decimal-string Standing exactly as sent (no Number rounding)', async () => {
    const huge = '123456789012345678901234567890'
    const fetchImpl = vi.fn<typeof fetch>(async () => jsonResponse({ standing: huge, rank: 3 }))
    const res = await clientWith(fetchImpl).request<{ standing: string }>('/api/v1/players/me/state')
    expect(res.data.standing).toBe(huge)
  })

  it('turns the documented error envelope into an ApiError', async () => {
    const fetchImpl = vi.fn<typeof fetch>(async () =>
      jsonResponse(
        { code: 'CHARTER_ALREADY_SELECTED', message: 'Already chosen.', retryable: false, correlationId: 'c-1' },
        409,
      ),
    )
    const err = await clientWith(fetchImpl)
      .request('/api/v1/players/me/charter', { method: 'PUT', body: { charter: 'DROVER' } })
      .catch((e: unknown) => e)
    expect(err).toBeInstanceOf(ApiError)
    expect(err).toMatchObject({
      status: 409,
      code: 'CHARTER_ALREADY_SELECTED',
      retryable: false,
      correlationId: 'c-1',
    })
  })

  it('reports an undocumented error body as BAD_RESPONSE, keeping the correlation header', async () => {
    const fetchImpl = vi.fn<typeof fetch>(
      async () => new Response('<html>Bad Gateway</html>', { status: 502, headers: { 'X-Correlation-Id': 'gw-9' } }),
    )
    const err = await clientWith(fetchImpl).request('/api/v1/species').catch((e: unknown) => e)
    expect(err).toMatchObject({ status: 502, code: 'BAD_RESPONSE', retryable: true, correlationId: 'gw-9' })
  })

  it('reports network/TLS failures as retryable NETWORK errors, never as a game result', async () => {
    const fetchImpl = vi.fn<typeof fetch>(async () => {
      throw new TypeError('Failed to fetch')
    })
    const err = await clientWith(fetchImpl).request('/api/v1/species').catch((e: unknown) => e)
    expect(err).toMatchObject({ status: 0, code: 'NETWORK', retryable: true })
  })

  it('flags 401 so the app can send the player back to sign in', async () => {
    const fetchImpl = vi.fn<typeof fetch>(async () =>
      jsonResponse({ code: 'UNAUTHENTICATED', message: 'Sign in.', retryable: false, correlationId: 'c-2' }, 401),
    )
    const err = (await clientWith(fetchImpl).request('/api/v1/players/me/state').catch((e: unknown) => e)) as ApiError
    expect(err.isUnauthenticated).toBe(true)
  })
})
