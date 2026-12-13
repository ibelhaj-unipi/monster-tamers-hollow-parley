import type { ErrorCode, ErrorResponse } from './types'

/**
 * The single place the app talks to the backend. It only ever calls
 * `${gatewayOrigin}/api/v1/...` (TR-05): absolute URLs, other origins and
 * non-API paths are rejected before any request is made.
 */

export type ClientErrorKind =
  | 'NETWORK' // request never got an HTTP response (offline, TLS failure, CORS)
  | 'BAD_RESPONSE' // response was not the documented JSON shape

export class ApiError extends Error {
  readonly status: number
  readonly code: ErrorCode | ClientErrorKind
  readonly retryable: boolean
  readonly correlationId: string | null

  constructor(init: {
    status: number
    code: ErrorCode | ClientErrorKind
    message: string
    retryable: boolean
    correlationId: string | null
  }) {
    super(init.message)
    this.name = 'ApiError'
    this.status = init.status
    this.code = init.code
    this.retryable = init.retryable
    this.correlationId = init.correlationId
  }

  get isUnauthenticated(): boolean {
    return this.status === 401
  }
}

export interface TokenSource {
  /** Current access token, or null when signed out. Kept in memory only. */
  getAccessToken(): Promise<string | null>
}

export interface RequestOptions {
  method?: 'GET' | 'POST' | 'PUT' | 'DELETE'
  body?: unknown
  /** Required by the Gateway for mutating POSTs. Reuse it when retrying the same action. */
  idempotencyKey?: string
  query?: Record<string, string | number | undefined>
  signal?: AbortSignal
}

export interface ApiResponse<T> {
  status: number
  data: T
  correlationId: string | null
  location: string | null
}

const API_PREFIX = '/api/v1/'

/**
 * Anything URL parsing could normalize into a different path: dot segments
 * (`.`/`..`, plain or percent-encoded), backslashes (treated as `/` by URL
 * parsing), encoded slashes, and query/fragment markers (use `query` instead).
 */
const UNSAFE_PATH = /(^|\/)(\.|%2e){1,2}(\/|$)|%2e|%2f|%5c|\\|[?#]/i

export function buildGatewayUrl(
  gatewayOrigin: string,
  path: string,
  query?: RequestOptions['query'],
): URL {
  if (!path.startsWith(API_PREFIX) || UNSAFE_PATH.test(path)) {
    throw new Error(`Refusing to call "${path}": only plain Gateway ${API_PREFIX}* paths are allowed.`)
  }
  const url = new URL(path, gatewayOrigin)
  // Check the *normalized* result too: it must be exactly the path we were given.
  if (url.origin !== gatewayOrigin || url.pathname !== path || !url.pathname.startsWith(API_PREFIX)) {
    throw new Error(`Refusing to call "${url.href}": only plain Gateway ${API_PREFIX}* paths are allowed.`)
  }
  for (const [key, value] of Object.entries(query ?? {})) {
    if (value !== undefined) url.searchParams.set(key, String(value))
  }
  return url
}

function isErrorResponse(value: unknown): value is ErrorResponse {
  if (typeof value !== 'object' || value === null) return false
  const v = value as Record<string, unknown>
  return (
    typeof v.code === 'string' &&
    typeof v.message === 'string' &&
    typeof v.retryable === 'boolean' &&
    typeof v.correlationId === 'string'
  )
}

export function createApiClient(deps: {
  gatewayOrigin: string
  tokens: TokenSource
  fetchImpl?: typeof fetch
}) {
  const doFetch = deps.fetchImpl ?? ((input, init) => globalThis.fetch(input, init))

  async function request<T>(path: string, options: RequestOptions = {}): Promise<ApiResponse<T>> {
    const url = buildGatewayUrl(deps.gatewayOrigin, path, options.query)
    const headers = new Headers({ Accept: 'application/json' })
    const token = await deps.tokens.getAccessToken()
    if (token) headers.set('Authorization', `Bearer ${token}`)
    if (options.idempotencyKey) headers.set('Idempotency-Key', options.idempotencyKey)
    if (options.body !== undefined) headers.set('Content-Type', 'application/json')

    let response: Response
    try {
      response = await doFetch(url, {
        method: options.method ?? 'GET',
        headers,
        body: options.body === undefined ? undefined : JSON.stringify(options.body),
        // No cookies to the API: auth is the bearer token only.
        credentials: 'omit',
        signal: options.signal,
      })
    } catch (cause) {
      if (cause instanceof DOMException && cause.name === 'AbortError') throw cause
      throw new ApiError({
        status: 0,
        code: 'NETWORK',
        message: 'Could not reach the game server. Check your connection and try again.',
        retryable: true,
        correlationId: null,
      })
    }

    const correlationId = response.headers.get('X-Correlation-Id')
    const text = await response.text()
    let json: unknown = undefined
    if (text) {
      try {
        json = JSON.parse(text)
      } catch {
        json = undefined
      }
    }

    if (!response.ok) {
      if (isErrorResponse(json)) {
        throw new ApiError({
          status: response.status,
          code: json.code,
          message: json.message,
          retryable: json.retryable,
          correlationId: json.correlationId,
        })
      }
      throw new ApiError({
        status: response.status,
        code: 'BAD_RESPONSE',
        message: `Unexpected response from the game server (HTTP ${response.status}).`,
        retryable: response.status >= 500,
        correlationId,
      })
    }

    if (response.status === 204 && options.method === 'DELETE') {
      return { status: 204, data: undefined as T, correlationId, location: response.headers.get('Location') }
    }

    if (json === undefined) {
      throw new ApiError({
        status: response.status,
        code: 'BAD_RESPONSE',
        message: 'The game server sent an empty or invalid response.',
        retryable: false,
        correlationId,
      })
    }

    return {
      status: response.status,
      data: json as T,
      correlationId,
      location: response.headers.get('Location'),
    }
  }

  return { request }
}

export type ApiClient = ReturnType<typeof createApiClient>

/** One key per user action; keep it and send the same key when retrying that action. */
export function newIdempotencyKey(): string {
  return crypto.randomUUID()
}
