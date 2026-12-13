# Hollow Parley documentation review

**Gameplay status: OWNER-SELECTED PROPOSAL — AWAITING FOUR-STUDENT APPROVAL.** This documentation publication is for review. It approves no gameplay implementation, teammate vote, merge or final professor compliance.

## Review order and responsibilities

The team approved the [named-team gameplay and API change](collection-service/named-team-review.md) as confirmed on 2026-12-13. This decision covers team selection and its integration contracts. The broader rulebook checklist remains separate.

1. Read the [complete v1.0 rulebook](gameplay/hollow-parley-rules-v1-proposed.md), especially calculations/fixtures (§§3–6/9), trusted reward protocol (§7), contracts (§8) and six unchecked approval groups (§12).
2. Use the [54-task backlog](backlog/proposed-github-issues.md) and [requirements matrix](requirements-traceability.md) to review ownership, proposed criteria and inferred dependencies. All twenty mandatory stories and twenty-two local technical requirement records remain covered; documentation coverage is not implemented compliance.
3. Consult the [original 36-decision draft](gameplay/hollow-parley-specification-draft.md) only as an unchanged audit archive. Its alternatives are preserved; the complete v1.0 proposal is the active team-review baseline.
4. Read the [handover](team-handover.md) for current implementation limits and independent work that can proceed.

| Reviewer | Main review focus | Record required |
|---|---|---|
| IHEB | Player Charter/Standing/Rank, canonical identity, integration, atomic base-plus-bonus settlement and CI coordination | Approve/revise exact revision; no vote pre-recorded |
| YOUNES | Exact ten-species data, starters, species-unlock/Bond rules, [named-team change and explicit selection](collection-service/named-team-review.md), actual Collection receipt and entitlement | Review DRAFT-08–14/49 and protocol F/T fixtures; record approve/revise |
| KUMAR | Sightings, seventeen-step order/traits, four outcomes, resultSeq, result/history and pending reward queue | Review DRAFT-15–20/41/50; confirm gameplay gate releases at result commit |
| ASAD | HTTPS Gateway/Keycloak integration, actor/service authorization, error/DTO contracts and Vue pending/rejected/result presentation | Review DRAFT-21–26/29/30/45/48/51; keep browser outside reward authority |

GitHub usernames are unverified and no issue or reviewer account assignment is inferred. Record all four decisions, date and exact revision in the rulebook checklist before gameplay implementation. Discuss service contracts before parallel implementation; a completed Gateway is not a prerequisite for isolated service endpoint work. No teammate is marked as having approved.

## Exact documentation publication allowlist

Only these six Markdown files are candidates for this feature branch/PR:

- `docs/team-review.md`
- `docs/team-handover.md`
- `docs/backlog/proposed-github-issues.md`
- `docs/requirements-traceability.md`
- `docs/gameplay/hollow-parley-specification-draft.md`
- `docs/gameplay/hollow-parley-rules-v1-proposed.md`

The original decision draft is preserved with SHA-256 `6d75ee96ca0df54eaaced5f5daf5302d938fa08aa636496b424a6dbc08541500`. Only the four-person workstream first names needed for team coordination are included; no contact details or inferred GitHub accounts are added.

## Exclusions and source availability

- Professor PDF and Excel workbook are **excluded** until explicit redistribution permission is confirmed. References in the documents identify locally available authoritative sources; those source links are intentionally absent from this PR. Authorized reviewers must use their own course-provided copies and the `Project backlog` worksheet. Paraphrased traceability does not reproduce the source documents.
- Private Mentor files, their contents and their private directory are excluded from the allowlist, PR body and attachments.
- Local session audit records are excluded because they contain session/environment and private-workflow metadata rather than team deliverables.
- Local `AGENTS.md` and agent configurations are excluded as unrelated workflow settings, not silently adopted team policy.
- The local Player Postman JSON collection and README are excluded from this documentation-only PR. Any mention is **LOCAL ONLY / NOT IN THIS PR**; live execution is unverified and requires a later scoped review/publication.
- Environment/credential files, certificates/keys, logs, generated output and application/test/infrastructure changes are excluded. No professor-source, private-library or unrelated symlink is allowed.

## Evidence and limits

Previously executed v1.0 document/math QA verified all ten species, exact modifier order, four reachable outcome fixtures, Bond/Rank boundaries, rarity fractions and legal progression witnesses. Independent abstract protocol checks covered duplicate/lost-acknowledgement delivery and ordered Collection/Player settlement; they were not SQL, HTTP or actual crash tests. Rulebook §13 records the scope. Historical Player tests/hosted CI remain labelled with their dates and scope in the handover/matrix.

For this publication candidate, required checks are: exactly fifty-four unique complete task records, twenty mandatory story IDs, twenty-two technical records, consistent confirmed ownership, acyclic implementation dependencies, exact original-draft preservation, source/secret/personal-data review of all six files, exact staged-file allowlist and whitespace/link checks. Independent QA/publication results are recorded before staging; no successful scan is assumed from this checklist. Missing-source file references are intentional exclusions, not permission to publish them. Documentation-only changes do not require claiming new runtime tests.

Only the current explicit owner request authorizes the dedicated documentation branch, reviewed exact-file commit, push and PR targeting `main`. It does not authorize pushing directly to `main`, merging, changing repository permissions, publishing excluded files or treating proposed rules as approved. A feature-branch PR may pass the publication gate while four-student gameplay approval and final professor compliance remain pending.
