<script setup lang="ts">
import { computed, onMounted, ref, shallowRef } from 'vue'
import { ApiError } from '@/api/client'
import type { CollectionEntry, Species, Team, TeamUpdate } from '@/api/types'
import ErrorNotice from '@/components/ErrorNotice.vue'
import LoadingNotice from '@/components/LoadingNotice.vue'
import { toApiError } from '@/composables/useAccount'
import { useServices } from '@/services'

const { auth, collection, player } = useServices()
const species = shallowRef<Species[]>([])
const owned = shallowRef<CollectionEntry[]>([])
const team = shallowRef<Team | null>(null)
const orderedMonsterIds = ref<string[]>([])
const selectedMonsterId = ref('')
const teams = shallowRef<Team[]>([])
const selectedTeamId = ref('')
const name = ref('')
const loading = ref(false)
const loaded = ref(false)
const saving = ref(false)
const error = shallowRef<ApiError | null>(null)
const saveError = shallowRef<ApiError | null>(null)

const speciesById = computed(() => new Map(species.value.map((item) => [item.speciesId, item])))
const availableMonsters = computed(() =>
  owned.value.filter((entry) => !orderedMonsterIds.value.includes(entry.monsterId)),
)
const canSave = computed(
  () => loaded.value && !saving.value && name.value.trim().length > 0 && orderedMonsterIds.value.length > 0 && orderedMonsterIds.value.length <= 3,
)

onMounted(() => void load())

async function load(): Promise<void> {
  loading.value = true
  loaded.value = false
  error.value = null
  saveError.value = null

  try {
    await player.provisionProfile()
    const [catalog, entries, savedTeams] = await Promise.all([
      collection.listSpecies(), collection.listSelfCollection(), collection.listTeams(),
    ])
    species.value = catalog
    owned.value = entries
    teams.value = savedTeams
    chooseTeam(savedTeams.find((item) => item.teamId === selectedTeamId.value)?.teamId ?? savedTeams[0]?.teamId ?? '')
    loaded.value = true
  } catch (cause) {
    error.value = toApiError(cause)
    if (error.value.isUnauthenticated) await auth.signOut()
  } finally {
    loading.value = false
  }
}

function chooseTeam(id: string): void {
  selectedTeamId.value = id
  team.value = teams.value.find((item) => item.teamId === id) ?? null
  name.value = team.value?.name ?? ''
  orderedMonsterIds.value = [...(team.value?.monsterIds ?? [])]
  saveError.value = null
}

function speciesName(monsterId: string): string {
  const speciesId = owned.value.find((entry) => entry.monsterId === monsterId)?.speciesId
  return speciesId ? speciesById.value.get(speciesId)?.name ?? speciesId : monsterId
}

function addMonster(): void {
  if (
    !selectedMonsterId.value ||
    orderedMonsterIds.value.length >= 3 ||
    !availableMonsters.value.some((entry) => entry.monsterId === selectedMonsterId.value)
  ) {
    return
  }
  orderedMonsterIds.value.push(selectedMonsterId.value)
  selectedMonsterId.value = ''
}

function moveMonster(index: number, offset: -1 | 1): void {
  const destination = index + offset
  if (destination < 0 || destination >= orderedMonsterIds.value.length) return
  const next = [...orderedMonsterIds.value]
  const current = next[index]!
  next[index] = next[destination]!
  next[destination] = current
  orderedMonsterIds.value = next
}

function removeMonster(index: number): void {
  orderedMonsterIds.value.splice(index, 1)
}

async function save(): Promise<void> {
  if (!canSave.value) return
  saving.value = true
  saveError.value = null
  const update: TeamUpdate = { name: name.value.trim(), monsterIds: [...orderedMonsterIds.value] }
  try {
    const saved = team.value
      ? await collection.updateTeam(team.value.teamId, update)
      : await collection.createTeam(update)
    teams.value = [...teams.value.filter((item) => item.teamId !== saved.teamId), saved]
    chooseTeam(saved.teamId)
  } catch (cause) {
    saveError.value = toApiError(cause)
    if (saveError.value.isUnauthenticated) await auth.signOut()
  } finally {
    saving.value = false
  }
}
async function deleteTeam(): Promise<void> {
  const selected = team.value
  if (!selected || saving.value || !window.confirm(`Delete team "${selected.name}"?`)) return
  saving.value = true
  saveError.value = null
  try {
    await collection.deleteTeam(selected.teamId)
    teams.value = teams.value.filter((item) => item.teamId !== selected.teamId)
    chooseTeam(teams.value[0]?.teamId ?? '')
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

      <div class="actions">
        <label for="saved-team">Saved team</label>
        <select id="saved-team" :value="selectedTeamId" :disabled="saving" @change="chooseTeam(($event.target as HTMLSelectElement).value)">
          <option value="">New team</option>
          <option v-for="item in teams" :key="item.teamId" :value="item.teamId">{{ item.name }}</option>
        </select>
        <label for="team-name">Team name</label>
        <input id="team-name" v-model="name" maxlength="80" :disabled="saving">
      </div>

      <ol class="team-list">
        <li v-for="(id, index) in orderedMonsterIds" :key="id" class="team-list__item">
          <span>
            <strong v-if="index === 0">Lead · </strong>{{ speciesName(id) }}
          </span>
          <div class="team-list__actions">
            <button
              type="button"
              class="button button--small button--secondary"
              :disabled="saving || index === 0"
              :aria-label="`Move ${speciesName(id)} earlier`"
              @click="moveMonster(index, -1)"
            >
              Move up
            </button>
            <button
              type="button"
              class="button button--small button--secondary"
              :disabled="saving || index === orderedMonsterIds.length - 1"
              :aria-label="`Move ${speciesName(id)} later`"
              @click="moveMonster(index, 1)"
            >
              Move down
            </button>
            <button
              type="button"
              class="button button--small button--secondary"
              :disabled="saving"
              :aria-label="`Remove ${speciesName(id)}`"
              @click="removeMonster(index)"
            >
              Remove
            </button>
          </div>
        </li>
      </ol>

      <p v-if="orderedMonsterIds.length === 0" class="hint">No species are assigned to this team.</p>

      <form class="actions" @submit.prevent="addMonster">
        <label for="team-species">Add an owned species</label>
        <select id="team-species" v-model="selectedMonsterId" :disabled="saving || availableMonsters.length === 0 || orderedMonsterIds.length >= 3">
          <option value="">Choose a species</option>
          <option v-for="entry in availableMonsters" :key="entry.monsterId" :value="entry.monsterId">
            {{ speciesName(entry.monsterId) }}
          </option>
        </select>
        <button
          type="submit"
          class="button button--secondary"
          :disabled="saving || !selectedMonsterId || orderedMonsterIds.length >= 3"
        >
          Add
        </button>
      </form>

      <ErrorNotice v-if="saveError" :error="saveError" @retry="load" />
      <button
        v-if="saveError?.status === 409"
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
        <button v-if="team" type="button" class="button button--secondary" :disabled="saving" @click="deleteTeam">
          Delete team
        </button>
        <RouterLink to="/collection" class="button button--secondary">View collection</RouterLink>
      </div>
    </template>
  </section>
</template>
