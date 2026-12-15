<script setup lang="ts">
import type { ApiError } from '@/api/client'

defineProps<{ error: ApiError }>()
const emit = defineEmits<{ retry: [] }>()
</script>

<template>
  <div class="notice notice--error" role="alert">
    <p class="notice__message">{{ error.message }}</p>
    <p v-if="error.correlationId" class="notice__meta">
      Reference: <code>{{ error.correlationId }}</code>
    </p>
    <button v-if="error.retryable" type="button" class="button button--secondary" @click="emit('retry')">
      Try again
    </button>
  </div>
</template>
