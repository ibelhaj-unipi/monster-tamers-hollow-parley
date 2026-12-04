<script setup lang="ts">
import { computed, onMounted, ref, shallowRef } from 'vue'
import type { ApiError } from '@/api/client'
import type { CollectionEntry, Species } from '@/api/types'
import ErrorNotice from '@/components/ErrorNotice.vue'
import LoadingNotice from '@/components/LoadingNotice.vue'
import { toApiError } from '@/composables/useAccount'
import { useServices } from '@/services'

const { auth, collection } = useServices()
const species = shallowRef<Species[]>([])
const owned = shallowRef<Pick<CollectionEntry, 'speciesId' | 'bond'>[]>([])
const loading = ref(false)
const loaded = ref(false)
const error = shallowRef<ApiError | null>(null)
const speciesById = computed(() => new Map(species.value.map((item) => [item.speciesId, item])))

onMounted(() => void load())

async function load(): Promise<void> {
  loading.value = true
  error.value = null
  try {
    const [catalog, entries] = await Promise.all([
      collection.listSpecies(),
      collection.listSelfCollection(),
    ])
    species.value = catalog
    owned.value = entries
    loaded.value = true
  } catch (cause) {
    error.value = toApiError(cause)
    if (error.value.isUnauthenticated) await auth.signOut()
  } finally {
    loading.value = false
  }
}

function speciesName(entry: Pick<CollectionEntry, 'speciesId' | 'bond'>): string {
  return speciesById.value.get(entry.speciesId)?.name ?? entry.speciesId
}
</script>

<template>
  <section class="panel">
    <h1>My collection</h1>
    <p>Owned species and their committed Bonds, as reported by Collection.</p>

    <LoadingNotice v-if="loading && !loaded" label="Loading your collection…" />
    <ErrorNotice v-if="error" :error="error" @retry="load" />

    <template v-if="loaded">
      <p v-if="owned.length === 0" class="notice" role="status">Your collection is empty.</p>
      <ul v-else class="cards">
        <li v-for="entry in owned" :key="entry.speciesId" class="card">
          <h2>{{ speciesName(entry) }}</h2>
          <p>Bond {{ entry.bond }}</p>
          <p v-if="speciesById.has(entry.speciesId)" class="card__meta">
            {{ speciesById.get(entry.speciesId)?.habitat }} ·
            {{ speciesById.get(entry.speciesId)?.rarity }}
          </p>
          <p v-else class="card__meta">Species details are not currently available.</p>
        </li>
      </ul>

      <p class="hint">{{ species.length }} species listed in the catalogue.</p>
      <RouterLink to="/team" class="button">Manage my team</RouterLink>
    </template>
  </section>
</template>
