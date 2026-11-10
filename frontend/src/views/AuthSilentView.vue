<script setup lang="ts">
import { onMounted } from 'vue'
import { useServices } from '@/services'

// Loaded inside a hidden iframe during silent sign-in; it only hands the result back.
const { auth } = useServices()
onMounted(() => auth.completeSilentSignIn().catch(() => undefined))
</script>

<template>
  <span />
</template>
