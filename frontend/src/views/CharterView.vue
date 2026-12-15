<script setup lang="ts">
import { onMounted, ref, shallowRef } from 'vue'
import { useRouter } from 'vue-router'
import type { ApiError } from '@/api/client'
import type { Charter } from '@/api/types'
import ErrorNotice from '@/components/ErrorNotice.vue'
import LoadingNotice from '@/components/LoadingNotice.vue'
import { toApiError, useAccount } from '@/composables/useAccount'
import { CHARTERS, charterName } from '@/content/display'
import { useServices } from '@/services'

const { auth, player } = useServices()
const router = useRouter()
const account = useAccount()

const choice = ref<Charter | null>(null)
const confirmed = ref(false)
const saving = ref(false)
const saveError = shallowRef<ApiError | null>(null)

onMounted(() => account.load())

async function save() {
  if (!choice.value || !confirmed.value) return
  saving.value = true
  saveError.value = null
  try {
    account.replace(await player.selectCharter(choice.value))
    await router.push('/account')
  } catch (e) {
    saveError.value = toApiError(e)
    // Someone (another tab?) already chose: show the real, committed choice.
    if (saveError.value.code === 'CHARTER_ALREADY_SELECTED') await account.load()
    else if (saveError.value.isUnauthenticated) await auth.signOut()
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <section class="panel">
    <h1>Choose your Charter</h1>

    <LoadingNotice v-if="account.loading.value && !account.state.value" />
    <ErrorNotice v-else-if="account.error.value" :error="account.error.value" @retry="account.load()" />

    <template v-else-if="account.state.value">
      <p v-if="account.state.value.charter" class="notice">
        Your Charter is <strong>{{ charterName(account.state.value.charter) }}</strong>. It can't be changed.
        <RouterLink to="/account">Back to my account</RouterLink>
      </p>

      <form v-else class="stack" @submit.prevent="save">
        <fieldset class="choices">
          <legend>Choose once; your selection cannot be changed.</legend>
          <label v-for="c in CHARTERS" :key="c.id" class="choice" :class="{ 'choice--selected': choice === c.id }">
            <input v-model="choice" type="radio" name="charter" :value="c.id">
            <span class="choice__name">{{ c.name }}</span>
            <span class="choice__blurb">{{ c.blurb }}</span>
          </label>
        </fieldset>

        <label class="confirm">
          <input v-model="confirmed" type="checkbox">
          I understand I can't change my Charter later.
        </label>

        <ErrorNotice v-if="saveError" :error="saveError" @retry="save" />

        <div class="actions">
          <button type="submit" class="button" :disabled="!choice || !confirmed || saving">
            {{ saving ? 'Saving…' : 'Confirm Charter' }}
          </button>
          <RouterLink to="/account" class="button button--secondary">Cancel</RouterLink>
        </div>
      </form>
    </template>
  </section>
</template>
