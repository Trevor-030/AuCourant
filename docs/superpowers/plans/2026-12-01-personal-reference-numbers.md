# Personal Reference Numbers Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** In Personal, suggest filing money-out payments by the number typed in their reference (1, 2, ...), and file them through a new number rule.

**Architecture:** A new rule kind `'ref'` checked first by both categorisers (`src/lib/categorise.ts`, `Categoriser.java`). A pure `src/lib/ref-suggest.ts` lists numbers worth suggesting. The Personal slice (`src/lib/personal.ts`) gets `fileReference` and `dismissReference`; Personal Home shows the suggestion cards and reuses a category picker.

**Tech Stack:** Expo SDK 58, React Native, TypeScript; Java (plain JDK, `sorting/` package); Node test scripts.

**Spec:** `docs/superpowers/specs/2026-12-01-personal-reference-numbers-design.md`

## Global Constraints

- A number rule matches only when `direction === 'out'` and `reference.trim() === rule.value` exactly. Rule values are 1 to 6 digits (`/^\d{1,6}$/`), leading zeros kept.
- Order in both categorisers: number rule, person rule, word rule, type rule, Uncategorised. `catSource: 'manual'` is never changed.
- New `CatSource` value `'ref'`; rule `label` is `Reference <n>`.
- Suggestion threshold: at least 2 uncategorised money-out payments; no existing `'ref'` rule; not dismissed. Sorted by count, most first; ties by number ascending.
- Home shows at most 3 suggestion cards, then "and N more".
- Copy: card *Reference 1 is on 6 payments.*; buttons **Choose a category**, **Not a category**; after filing *Moved 6 payments to Food. New payments with reference 1 go there too.* with **Undo**; detail line *Set by your rule for reference 1.*
- Church and Organisation are untouched. `src/lib/ref-suggest.ts` stays free of React Native imports.
- Commits: one conventional commit per file, pushed to `origin master` only when the user asks.

## Review Focus

- A reference with spaces or a trailing dot, like `" 1 "` or `"1."`: `" 1 "` matches (trimmed), `"1."` does not (not a whole number). Test in Task 1.
- `"01"` and `"1"` are different numbers. Test in Task 1 and Task 2.
- A reversal (money in) carrying the original reference `1` is not filed by the rule. Test in Task 1.
- Filing then Undo: payments go back to exactly what they were, including ones that were filed by a person rule before. Test in Task 3.
- Old saved settings without `pRefDismissed`: app opens, nothing dismissed. Covered by Task 3's hydrate guard (`Array.isArray`).

---

### Task 1: Number rule in both categorisers

**Files:**
- Modify: `src/lib/personal-data.ts` (`CatSource` gains `'ref'`; `CategoryRule.kind` gains `'ref'`; add `REF_NUMBER = /^\d{1,6}$/` export)
- Modify: `src/lib/categorise.ts:9-18`
- Modify: `native/android/java/com/aucourant/sorting/Categoriser.java` (`categorise`, class comment)
- Test: `scripts/test-inbox.js` (after line 248)

**Interfaces:**
- Produces: `CategoryRule` with `kind: 'person' | 'word' | 'ref'`; `CatSource` includes `'ref'`; `REF_NUMBER: RegExp`; `refOf(t: PTx): string | null` in `categorise.ts` (trimmed reference when `direction === 'out'` and it matches `REF_NUMBER`, else null).

- [ ] **Step 1: Write failing checks in `scripts/test-inbox.js`** — rules `R = [{ id: 'x1', kind: 'ref', value: '1', label: 'Reference 1', categoryId: 'food' }, ...SEED_RULES]` over hand-made payments based on a seed `sent` payment from `pSeed`:
  - reference `'1'` → `{categoryId:'food', catSource:'ref'}` in both Java and TS
  - references `'10'`, `'01'`, `'1.'`, `'2024'` → not `'ref'`
  - reference `' 1 '` → `'ref'`
  - a `received` or `reversal` payment with reference `'1'` → not `'ref'`
  - a payment to Ama (person rule `r-ama`) with reference `'1'` → `'ref'` (number beats person)
  - the same with `catSource: 'manual'` → unchanged
  - `canonical(java categoriseAll) === canonical(ts categoriseAll)` over all of the above
- [ ] **Step 2: Run** `npm run test:inbox`. Expected: the new checks FAIL.
- [ ] **Step 3: Implement** — types in `personal-data.ts`; in `categorise.ts` add `refOf` and check `'ref'` rules first; in `Categoriser.java` the same as a first loop (`"out".equals(t.direction)`, `t.reference.trim()`, `matches("\\d{1,6}")`). No regex flags (Android rejects some; `test:parser` checks).
- [ ] **Step 4: Run** `npm run test:inbox && npm run test:parser && npx tsc --noEmit`. Expected: all pass.
- [ ] **Step 5: Commit** each file on its own (`feat(personal): ...`, `feat(sorting): ...`, `test(inbox): ...`).

### Task 2: Suggestions (pure)

**Files:**
- Create: `src/lib/ref-suggest.ts`
- Create: `scripts/test-ref-suggest.js` (same loader as `scripts/test-personal-merge.js`)
- Modify: `package.json` (`"test:refs": "node scripts/test-ref-suggest.js"`)

**Interfaces:**
- Consumes: `refOf` from Task 1.
- Produces: `type RefSuggestion = { number: string; count: number }`; `refSuggestions(txs: PTx[], rules: CategoryRule[], dismissed: string[]): RefSuggestion[]`.

- [ ] **Step 1: Write failing checks:**
  - two uncategorised `sent` with reference `'1'` → `[{number:'1', count:2}]`
  - one only → `[]`
  - two with `'1'` but one already has a category → `[]`
  - `'1'` × 3 and `'2'` × 5 → `['2','1']` order; `'3'` × 2 and `'2'` × 2 → `'2'` first
  - a `'ref'` rule for `'1'` exists → `'1'` left out; `dismissed: ['1']` → left out
  - `'01'` × 2 and `'1'` × 2 → two separate suggestions
  - money in with `'1'` × 2 → `[]`; reference `'fuel'` × 2 → `[]`
- [ ] **Step 2: Run** `npm run test:refs`. Expected: FAIL (module missing).
- [ ] **Step 3: Implement** `refSuggestions` (count `refOf(t)` over `t.categoryId === null`, filter, sort).
- [ ] **Step 4: Run** `npm run test:refs && npx tsc --noEmit`. Expected: pass.
- [ ] **Step 5: Commit** each file on its own.

### Task 3: File and dismiss in the Personal slice

**Files:**
- Modify: `src/lib/personal.ts` (state `refDismissed`, `fileReference`, `dismissReference`, `refSuggestions` memo; export them and `setRefDismissed`)
- Modify: `src/lib/store.tsx:242-245` (add `pRefDismissed: personal.refDismissed` to `settings`) and `hydrate` (`if (Array.isArray(st.pRefDismissed)) personal.setRefDismissed(st.pRefDismissed as string[])`)
- Modify: `src/lib/ref-suggest.ts` + `scripts/test-ref-suggest.js` (pure helper below)

**Interfaces:**
- Consumes: `refSuggestions`, `categoriseAll`.
- Produces (on `useApp()`): `refSuggestions: RefSuggestion[]`; `fileReference(number: string, categoryId: string, label?: string): void`; `dismissReference(number: string): void`. Pure: `withRefRule(rules: CategoryRule[], number: string, categoryId: string, id: string): CategoryRule[]` in `ref-suggest.ts` (puts the rule first, replaces an existing `'ref'` rule for that number).

- [ ] **Step 1: Write failing checks** for `withRefRule` and a round trip: `categoriseAll(txs, withRefRule(rules,'1','food','r1'))` files the 2 payments; restoring the snapshot of payments whose `categoryId`/`catSource` changed gives back the original list exactly (including one that was `'person'`).
- [ ] **Step 2: Run** `npm run test:refs`. Expected: FAIL.
- [ ] **Step 3: Implement** `withRefRule`; in `personal.ts`, `fileReference` saves the changed payments, sets rules, runs `categoriseAll`, notifies with the spec copy and an Undo that restores rules and payments (same pattern as `setCategory`'s Move them); `dismissReference` appends to `refDismissed` with Undo that removes it.
- [ ] **Step 4: Run** `npm run test:refs && npx tsc --noEmit`. Expected: pass.
- [ ] **Step 5: Commit** each file on its own.

### Task 4: Screens

**Files:**
- Modify: `src/screens/personal/shared.tsx` (`CategorySheet` gains an optional `onChoose?: (id: string, label?: string) => void` and `title?: string`; when `onChoose` is given it is called instead of `setCategory`, and Uncategorised is not offered)
- Modify: `src/screens/personal/home.tsx` (suggestion cards under Needs attention; count them into `attention`)
- Modify: `src/screens/personal/transactions.tsx:181` (`'ref'` line: *Set by your rule for reference N.* using the payment's trimmed reference)
- Modify: `src/screens/personal/categories.tsx` (rule rows for `'ref'` read *Reference 1 → Food*)

**Interfaces:**
- Consumes: `refSuggestions`, `fileReference`, `dismissReference` from Task 3.

- [ ] **Step 1: Implement** the cards with kit components (`Surface`, `Row`, `Button`, `T`), tokens only; at most 3, then a line *and N more* (tapping it shows all). **Choose a category** opens `CategorySheet` with `title="File reference 1"` and `onChoose={(id, label) => fileReference('1', id, label)}`.
- [ ] **Step 2: Run** `npx tsc --noEmit` and every suite: `npm run test:parser && npm run test:inbox && npm run test:persist && npm run test:report && npm run test:search && npm run test:merge && npm run test:refs && npm run test:plugin`. Expected: all pass.
- [ ] **Step 3: Check on screen** with the sample data in a dev build or Metro: add two sample `sent` payments with reference `1` in `personal-data.ts` only if the sample has none (keep `test:inbox` passing; the raw SMS wording must match the Java templates). The card appears; Choose a category files them and Undo restores; Not a category hides it.
- [ ] **Step 4: Commit** each file on its own.

### Task 5: Docs

**Files:**
- Modify: `docs/architecture-personal.md` (categoriser list gets *0. Number rule* on money out; the "references stay a note" bullet says numeric references on money out can file payments)
- Modify: `AGENTS.md` (layout line for `ref-suggest.ts`; `npm run test:refs` in Commands)

- [ ] **Step 1: Edit both docs.**
- [ ] **Step 2: Commit** each file on its own.
