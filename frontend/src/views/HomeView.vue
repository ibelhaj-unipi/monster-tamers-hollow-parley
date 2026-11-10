<script setup lang="ts">
import { computed, watchEffect } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useServices } from '@/services'

const { auth } = useServices()
const route = useRoute()
const router = useRouter()

const returnTo = computed(() => {
  const value = route.query.returnTo
  return typeof value === 'string' && value.startsWith('/') && !value.startsWith('//') ? value : '/account'
})

watchEffect(() => {
  if (auth.user.value) void router.replace(returnTo.value)
})

async function signIn() {
  await auth.signIn(returnTo.value)
  // Mock sign-in completes immediately; real sign-in leaves the page.
  if (auth.user.value) await router.replace(await auth.completeSignIn())
}

async function register() {
  await auth.register(returnTo.value)
  if (auth.user.value) await router.replace(await auth.completeSignIn())
}
</script>

<template>
  <section class="panel panel--hero">
    <h1>Hollow Parley</h1>
    <p>Prepare your team, meet wild monsters and win them over through negotiation.</p>
    <div class="actions">
      <button type="button" class="button" @click="signIn">Sign in</button>
      <button type="button" class="button button--secondary" @click="register">Create account</button>
    </div>
  </section>
</template>
