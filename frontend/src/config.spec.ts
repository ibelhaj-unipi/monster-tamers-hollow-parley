import { loadConfig, localDemoRedirect, parseGatewayOrigin } from './config'

describe('local demo sign-in origin', () => {
  const settings = loadConfig({ MODE: 'development' } as ImportMetaEnv)

  it.each([5173, 5174])('keeps the route and port %i on localhost', (port) => {
    const route = '/collection?page=2#team'
    expect(localDemoRedirect(`http://127.0.0.1:${port}${route}`, settings))
      .toBe(`http://localhost:${port}${route}`)
  })

  it.each([
    'http://localhost:5173/',
    'http://127.0.0.1:5175/',
    'http://127.0.0.1:5173/auth/callback',
    'https://example.org/',
  ])('leaves %s unchanged', (href) => {
    expect(localDemoRedirect(href, settings)).toBeNull()
  })

  it('skips mocks and external identity providers', () => {
    const href = 'http://127.0.0.1:5173/'
    expect(localDemoRedirect(href, { ...settings, useMocks: true })).toBeNull()
    expect(localDemoRedirect(href, { ...settings, oidcAuthority: 'https://example.org' })).toBeNull()
  })
})

describe('parseGatewayOrigin', () => {
  it('accepts an https origin', () => {
    expect(parseGatewayOrigin('https://localhost:8443')).toBe('https://localhost:8443')
    expect(parseGatewayOrigin('https://localhost:8443/')).toBe('https://localhost:8443')
  })

  it.each([
    ['plain http', 'http://localhost:8443'],
    ['a path', 'https://localhost:8443/api'],
    ['a query string', 'https://localhost:8443/?x=1'],
    ['credentials', 'https://user:pw@localhost:8443'],
    ['garbage', 'not a url'],
  ])('rejects %s', (_label, value) => {
    expect(() => parseGatewayOrigin(value)).toThrow()
  })
})

describe('loadConfig', () => {
  it('defaults to the local HTTPS Gateway and the hollow-parley realm', () => {
    const cfg = loadConfig({ MODE: 'development' } as ImportMetaEnv)
    expect(cfg.gatewayOrigin).toBe('https://localhost:8443')
    expect(cfg.oidcAuthority).toBe('https://localhost:8443/auth/realms/hollow-parley')
    expect(cfg.oidcClientId).toBe('hollow-parley-web')
    expect(cfg.useMocks).toBe(false)
  })

  it('turns on mocks only in mock mode', () => {
    expect(loadConfig({ MODE: 'mock' } as ImportMetaEnv).useMocks).toBe(true)
  })
})
