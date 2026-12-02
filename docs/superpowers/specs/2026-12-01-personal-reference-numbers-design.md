# Personal: suggest categories from reference numbers

Date: 2026-12-01. Status: approach A chosen by the user; this doc waits for approval.

## Why

When sending money, the user types a number in the reference to say what it was for (1 = Food, 2 = Transport, ...). Today Personal treats a reference as a note only (`docs/architecture-personal.md`, "Group and references stay for church and organisation"), so each of those payments has to be categorised by hand. The app should notice these numbers and offer to file them, so a number is set up once and then works by itself.

## Goals

- Spot numeric references the user keeps using on money they send, and suggest putting each one in a category.
- One tap on a category files every matching payment, now and in future scans, with Undo.
- The user can say a number is not a category, and it is never suggested again.

## Non-goals

- Money received. Those references are typed by the people paying, so a number there is not the user's code.
- Setting numbers up by hand before any payment exists (option B). Can come later.
- Church and organisation mode. Their codes and groups are untouched.

## Anti-goals

- A rule for "1" must never catch "10", "21" or "2024". Matching is on the whole reference only.
- A category the user chose by hand (`catSource: 'manual'`) is never changed.

## Approaches considered

- **A. The app spots repeated numbers and suggests them (chosen).** Works without setup; needs a number used twice before it is suggested.
- B. The user writes the list in Settings, like the group setup step. Simpler, but suggests nothing and has to be remembered.
- C. Ask only inside the existing "Move them" message. Smallest change, but the user still has to find the first payment.

## Design

**Number rule.** `CategoryRule.kind` gains `'ref'`: `value` is the number (digits only, 1 to 6 digits, leading zeros kept as typed), `label` is `Reference 1`. It matches a payment when the payment is money out (`direction === 'out'`) and its trimmed reference equals `value` exactly. The categoriser order becomes: number rule, person rule, word rule, type rule, Uncategorised. Manual choices stay out of reach as today (`categoriseAll`). New `CatSource` value `'ref'`; the payment detail reads "Set by your rule for reference 1."

**Suggestions.** A pure function (`src/lib/ref-suggest.ts`) lists numbers that:
- are the whole reference of at least 2 money-out payments with no category,
- have no number rule yet,
- the user has not dismissed.

Sorted by how many payments carry them, most first. Each suggestion has the number and the payment count.

**Home.** Under "Needs attention", one card per suggestion (at most 3, then "and N more"): *Reference 1 is on 6 payments.* with **Choose a category** and **Not a category**.
- Choose a category opens the existing category picker. Picking one adds the number rule, re-runs `categoriseAll`, and shows *Moved 6 payments to Food. New payments with reference 1 go there too.* with **Undo** (removes the rule and restores the payments).
- Not a category adds the number to a saved dismissed list. Undo is offered.

**Manage categories.** Number rules appear in the existing Rules list as *Reference 1 → Food* and can be removed there, like other rules. Removing a rule makes the number eligible for suggestion again.

**Both categorisers.** The categoriser exists twice: `Categoriser.java` files new payments during a scan, `src/lib/categorise.ts` handles edits on screen. The number rule goes in both, along with the new `'ref'` kind and source in `Model.java`. `npm run test:inbox` checks that the two agree.

**Saved state.** Rules are already saved. The dismissed list is a small array of strings, so it is saved as a setting (`pRefDismissed`, through the existing `saveSettings` and read back in `hydrate`), with no new Room kind. In data saved before this change it is missing, which means empty. The Java model needs no change: `kind` and `catSource` are already plain strings there.

**Docs.** `docs/architecture-personal.md`: the categoriser section gets the number rule, and the "references stay a note" bullet says numeric references on money out can now file payments.

## Tests

A Node test script (`test:refs`, same style as `test:merge`): exact matching ("1" vs "10", "01", " 1 "), money in ignored, rule order (number beats person, manual untouched), suggestion threshold and sorting, dismissed and already-ruled numbers left out, undo restores payments and rules.

## Left to the builder

Card wording and layout within the existing Home style; where the dismissed list lives in the store; whether the picker is reused as is or wrapped.
