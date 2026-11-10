<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useServices } from '@/services'

const { auth } = useServices()
const router = useRouter()
const failed = ref(false)

onMounted(async () => {
  try {
    await router.replace(await auth.completeSignIn())
  } catch {
    failed.value = true
  }
})
</script>

<template>
  <section class="panel">
    <p v-if="!failed" role="status">Signing you in…</p>
    <div v-else class="notice notice--error" role="alert">
      <p>Sign-in didn't complete. Please try again.</p>
      <RouterLink to="/" class="button">Back to start</RouterLink>
    </div>
  </section>
</template>
