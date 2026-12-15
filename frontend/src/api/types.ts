/**
 * Friendly names for the types generated from docs/api/gateway.openapi.yaml.
 * Regenerate schema.d.ts with `npm run gen:api` whenever the spec changes.
 */
import type { components } from './schema'

type Schemas = components['schemas']

export type PlayerProfile = Schemas['PlayerProfile']
export type PlayerState = Schemas['PlayerState']
export type Charter = Schemas['Charter']
export type Rank = Schemas['Rank']
export type OnboardingStatus = Schemas['OnboardingStatus']
export type OnboardingAck = Schemas['OnboardingAck']
export type Species = Schemas['Species']
export type SpeciesPage = Schemas['SpeciesPage']
export type OwnedMonster = Schemas['OwnedMonster']
export type CollectionEntry = Pick<OwnedMonster, 'monsterId' | 'bond'> & { speciesId: string }
export type CollectionPage = Schemas['CollectionPage']
export type Team = Schemas['Team']
export type TeamUpdate = Schemas['TeamUpdate']
export type ErrorCode = Schemas['ErrorCode']
export type ErrorResponse = Schemas['ErrorResponse']
/** Nonnegative integer sent as a decimal string. Never convert with Number(). */
export type DecimalString = Schemas['DecimalString']
