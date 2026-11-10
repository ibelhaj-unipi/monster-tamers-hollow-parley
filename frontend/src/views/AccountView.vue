<script setup lang="ts">
import { onMounted, watch } from 'vue'
import ErrorNotice from '@/components/ErrorNotice.vue'
import LoadingNotice from '@/components/LoadingNotice.vue'
import { useAccount } from '@/composables/useAccount'
import { useOnboarding } from '@/composables/useOnboarding'
import { charterName, onboardingLabel, rankName } from '@/content/display'

const account = useAccount()
const onboarding = useOnboarding((s) => account.replace(s))

onMounted(() => account.load())

// If the page opens while onboarding is already running, keep watching it.
watch(
  () => account.state.value?.onboardingStatus,
  (status) => {
    if (status === 'PENDING' && !onboarding.busy.value) onboarding.watchPending()
  },
)
</script>

<template>
  <section class="panel">
    <h1>My account</h1>

    <LoadingNotice v-if="account.loading.value && !account.state.value" label="Loading your account…" />
    <ErrorNotice v-else-if="account.error.value" :error="account.error.value" @retry="account.load()" />

    <dl v-if="account.state.value" class="facts">
      <div class="facts__row">
        <dt>Charter</dt>
        <dd>
          {{ charterName(account.state.value.charter) }}
          <RouterLink v-if="!account.state.value.charter" to="/account/charter" class="button button--small">
            Choose your Charter
          </RouterLink>
        </dd>
      </div>
      <div class="facts__row">
        <dt>Standing</dt>
        <!-- Standing is a decimal string from the server; shown as-is, never converted to Number. -->
        <dd data-test="standing">{{ account.state.value.standing }}</dd>
      </div>
      <div class="facts__row">
        <dt>Rank</dt>
        <dd>{{ account.state.value.rank }} · {{ rankName(account.state.value.rank) }}</dd>
      </div>
      <div class="facts__row">
        <dt>Starter monsters</dt>
        <dd>
          <span aria-live="polite">{{ onboardingLabel(account.state.value.onboardingStatus) }}</span>
          <button
            v-if="account.state.value.charter && account.state.value.onboardingStatus === 'NOT_STARTED'"
            type="button"
            class="button button--small"
            :disabled="onboarding.busy.value"
            @click="onboarding.start(account.state.value)"
          >
            Get my starters
          </button>
          <span v-else-if="!account.state.value.charter" class="hint">Choose your Charter first.</span>
        </dd>
      </div>
    </dl>

    <ErrorNotice
      v-if="onboarding.error.value && account.state.value"
      :error="onboarding.error.value"
      @retry="onboarding.start(account.state.value)"
    />
    <div v-if="onboarding.timedOut.value" class="notice" role="status">
      This is taking longer than expected. Your starters will appear when setup finishes.
      <button type="button" class="button button--secondary" @click="account.load()">Check again</button>
    </div>
  </section>
</template>
