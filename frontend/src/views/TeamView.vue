<script setup lang="ts">
import { computed, onMounted, ref, shallowRef } from 'vue'
import { ApiError } from '@/api/client'
import type { CollectionEntry, PlayerState, Species, Team, TeamUpdate } from '@/api/types'
import ErrorNotice from '@/components/ErrorNotice.vue'
import LoadingNotice from '@/components/LoadingNotice.vue'
import { toApiError } from '@/composables/useAccount'
import { useServices } from '@/services'

const { auth, collection, player } = useServices()
const species = shallowRef<Species[]>([])
const owned = shallowRef<Pick<CollectionEntry, 'speciesId' | 'bond'>[]>([])
const team = shallowRef<Team | null>(null)
const orderedSpeciesIds = ref<string[]>([])
const selectedSpeciesId = ref('')
const rulesVersion = ref<string | null>(null)
const loading = ref(false)
const loaded = ref(false)
const saving = ref(false)
const error = shallowRef<ApiError | null>(null)
const saveError = shallowRef<ApiError | null>(null)
const versionError = shallowRef<ApiError | null>(null)

const speciesById = computed(() => new Map(species.value.map((item) => [item.speciesId, item])))
const availableSpecies = computed(() =>
  owned.value.filter((entry) => !orderedSpeciesIds.value.includes(entry.speciesId)),
)
const canSave = computed(
  () => loaded.value && !saving.value && rulesVersion.value !== null && orderedSpeciesIds.value.length <= 3,
)

onMounted(() => void load())

async function load(): Promise<void> {
  loading.value = true
  loaded.value = false
  error.value = null
  saveError.value = null
  versionError.value = null

  try {
    await player.provisionProfile()
    const [catalog, entries, savedTeam] = await Promise.all([
      collection.listSpecies(),
      collection.listSelfCollection(),
      collection.getSelfTeam().catch((cause: unknown) => {
        if (cause instanceof ApiError && cause.status === 404 && cause.code === 'RESOURCE_NOT_FOUND') return null
        throw cause
      }),
    ])

    species.value = catalog
    owned.value = entries
    team.value = savedTeam
    orderedSpeciesIds.value = [...(savedTeam?.orderedSpeciesIds ?? [])]
    rulesVersion.value = savedTeam?.rulesVersion ?? null
    loaded.value = true

    if (!savedTeam) {
      try {
        const state: PlayerState = await player.getState()
        rulesVersion.value = state.rulesVersion ?? null
      } catch (cause) {
        versionError.value = toApiError(cause)
        if (versionError.value.isUnauthenticated) await auth.signOut()
      }
    }
  } catch (cause) {
    error.value = toApiError(cause)
    if (error.value.isUnauthenticated) await auth.signOut()
  } finally {
    loading.value = false
  }
}

function speciesName(id: string): string {
  return speciesById.value.get(id)?.name ?? id
}

function addSpecies(): void {
  if (
    !selectedSpeciesId.value ||
    orderedSpeciesIds.value.length >= 3 ||
    !availableSpecies.value.some((entry) => entry.speciesId === selectedSpeciesId.value)
  ) {
    return
  }
  orderedSpeciesIds.value.push(selectedSpeciesId.value)
  selectedSpeciesId.value = ''
}

function moveSpecies(index: number, offset: -1 | 1): void {
  const destination = index + offset
  if (destination < 0 || destination >= orderedSpeciesIds.value.length) return
  const next = [...orderedSpeciesIds.value]
  const current = next[index]!
  next[index] = next[destination]!
  next[destination] = current
  orderedSpeciesIds.value = next
}

function removeSpecies(index: number): void {
  orderedSpeciesIds.value.splice(index, 1)
}

async function save(): Promise<void> {
  if (!canSave.value || !rulesVersion.value) return
  saving.value = true
  saveError.value = null
  const update: TeamUpdate = {
    expectedTeamVersion: team.value?.teamVersion ?? null,
    orderedSpeciesIds: [...orderedSpeciesIds.value],
    rulesVersion: rulesVersion.value,
  }

  try {
    const saved = await collection.replaceSelfTeam(update)
    team.value = saved
    rulesVersion.value = saved.rulesVersion
    orderedSpeciesIds.value = [...saved.orderedSpeciesIds]
  } catch (cause) {
    saveError.value = toApiError(cause)
    if (saveError.value.isUnauthenticated) await auth.signOut()
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <section class="panel">
    <h1>My team</h1>
    <p>Arrange up to three owned species. Collection decides whether the saved team is valid.</p>

    <LoadingNotice v-if="loading" label="Loading your team…" />
    <ErrorNotice v-if="error" :error="error" @retry="load" />

    <template v-if="loaded">
      <p v-if="team" class="notice" role="status">
        Server validation: <strong>{{ team.valid ? 'Valid' : 'Invalid' }}</strong>
        <span v-if="team.validationCodes.length"> — {{ team.validationCodes.join(', ') }}</span>
      </p>
      <p v-else class="notice" role="status">No saved team yet.</p>

      <ErrorNotice v-if="versionError" :error="versionError" @retry="load" />
      <p v-else-if="!rulesVersion" class="notice" role="status">
        Saving a new team is pending until Player provides the current rules version.
      </p>

      <ol class="team-list">
        <li v-for="(id, index) in orderedSpeciesIds" :key="id" class="team-list__item">
          <span>
            <strong v-if="index === 0">Lead · </strong>{{ speciesName(id) }}
          </span>
          <div class="team-list__actions">
            <button
              type="button"
              class="button button--small button--secondary"
              :disabled="index === 0"
              :aria-label="`Move ${speciesName(id)} earlier`"
              @click="moveSpecies(index, -1)"
            >
              Move up
            </button>
            <button
              type="button"
              class="button button--small button--secondary"
              :disabled="index === orderedSpeciesIds.length - 1"
              :aria-label="`Move ${speciesName(id)} later`"
              @click="moveSpecies(index, 1)"
            >
              Move down
            </button>
            <button
              type="button"
              class="button button--small button--secondary"
              :aria-label="`Remove ${speciesName(id)}`"
              @click="removeSpecies(index)"
            >
              Remove
            </button>
          </div>
        </li>
      </ol>

      <p v-if="orderedSpeciesIds.length === 0" class="hint">No species are assigned to this team.</p>

      <form class="actions" @submit.prevent="addSpecies">
        <label for="team-species">Add an owned species</label>
        <select id="team-species" v-model="selectedSpeciesId" :disabled="availableSpecies.length === 0 || orderedSpeciesIds.length >= 3">
          <option value="">Choose a species</option>
          <option v-for="entry in availableSpecies" :key="entry.speciesId" :value="entry.speciesId">
            {{ speciesName(entry.speciesId) }}
          </option>
        </select>
        <button
          type="submit"
          class="button button--secondary"
          :disabled="!selectedSpeciesId || orderedSpeciesIds.length >= 3"
        >
          Add
        </button>
      </form>

      <ErrorNotice v-if="saveError" :error="saveError" @retry="save" />
      <button
        v-if="saveError?.code === 'VERSION_CONFLICT'"
        type="button"
        class="button button--secondary"
        @click="load"
      >
        Reload the latest team
      </button>

      <div class="actions">
        <button type="button" class="button" :disabled="!canSave" @click="save">
          {{ saving ? 'Saving…' : 'Save team' }}
        </button>
        <RouterLink to="/collection" class="button button--secondary">View collection</RouterLink>
      </div>
    </template>
  </section>
</template>
