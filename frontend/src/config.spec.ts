import { loadConfig, parseGatewayOrigin } from './config'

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
