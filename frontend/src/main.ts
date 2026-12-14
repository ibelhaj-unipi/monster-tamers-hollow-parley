import { createApp } from 'vue'
import App from './App.vue'
import { config, localDemoRedirect } from './config'
import { createAppRouter } from './router'
import { createServices, provideServices } from './services'
import './styles.css'

async function bootstrap() {
  const redirect = localDemoRedirect(window.location.href, config)
  if (redirect) {
    window.location.replace(redirect)
    return
  }

  // Checked against the build-time mode so the mock Gateway is left out of real builds entirely.
  if (import.meta.env.MODE === 'mock') {
    const { startMockGateway } = await import('./mocks/browser')
    await startMockGateway(config.gatewayOrigin)
  }

  const services = createServices(config)
  const isAuthRedirect = window.location.pathname.startsWith('/auth/')
  if (!isAuthRedirect) await services.auth.restore()

  const app = createApp(App)
  provideServices(app, services)
  app.use(createAppRouter(services.auth))
  app.mount('#app')
}

void bootstrap()
