<script setup lang="ts">
import { useServices } from '@/services'

const { auth, config } = useServices()
</script>

<template>
  <header class="header">
    <RouterLink to="/" class="header__brand">Hollow Parley</RouterLink>
    <nav v-if="auth.user.value" class="header__nav" aria-label="Main">
      <RouterLink to="/account">My account</RouterLink>
      <RouterLink to="/collection">Collection</RouterLink>
      <RouterLink to="/team">My team</RouterLink>
    </nav>
    <div class="header__user">
      <span v-if="config.useMocks" class="badge" title="Running against the in-browser mock Gateway">Mock API</span>
      <template v-if="auth.user.value">
        <span class="header__name">{{ auth.user.value.name }}</span>
        <button type="button" class="button button--link" @click="auth.signOut()">Sign out</button>
      </template>
    </div>
  </header>
</template>
