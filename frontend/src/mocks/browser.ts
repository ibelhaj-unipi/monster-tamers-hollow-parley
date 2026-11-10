import { setupWorker } from 'msw/browser'
import { createMockBackend } from './handlers'

export async function startMockGateway(gatewayOrigin: string): Promise<void> {
  const { handlers } = createMockBackend(gatewayOrigin)
  const worker = setupWorker(...handlers)
  await worker.start({
    // Fail loudly if the app calls anything the mock Gateway doesn't know.
    onUnhandledRequest(request, print) {
      const url = new URL(request.url)
      if (url.origin === window.location.origin) return // the app's own files
      print.error()
    },
    quiet: true,
  })
}
