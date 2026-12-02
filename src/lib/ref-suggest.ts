import { categorise, refOf } from './categorise'
import type { CategoryRule, PTx } from './personal-data'

/**
 * Personal: numbers the user types as the reference of money out (1 = Food, ...), and which of them to
 * suggest filing (docs/superpowers/specs/2026-12-01-personal-reference-numbers-design.md). Pure, no React Native.
 */

export type RefSuggestion = { number: string; count: number }

/** A number is suggested once it is the whole reference of 2 or more uncategorised payments out. */
const AT_LEAST = 2

/**
 * Numbers worth a category: on at least 2 money-out payments with no category, with no number rule yet,
 * and not dismissed. The count is every payment filing would move (all but those filed by hand), so the
 * card and the message after filing agree. Most payments first; a tie goes by number.
 */
export function refSuggestions(txs: PTx[], rules: CategoryRule[], dismissed: string[]): RefSuggestion[] {
  const skip = new Set([...dismissed, ...rules.filter((r) => r.kind === 'ref').map((r) => r.value)])
  const loose = new Map<string, number>()
  const counts = new Map<string, number>()
  for (const t of txs) {
    // A payment the user filed by hand, even as Uncategorised, is their choice; filing would not move it.
    if (t.catSource === 'manual') continue
    const number = refOf(t)
    if (number === null || skip.has(number)) continue
    counts.set(number, (counts.get(number) ?? 0) + 1)
    if (t.categoryId === null) loose.set(number, (loose.get(number) ?? 0) + 1)
  }
  return [...counts]
    .filter(([number]) => (loose.get(number) ?? 0) >= AT_LEAST)
    .map(([number, count]) => ({ number, count }))
    .sort((a, b) => b.count - a.count || Number(a.number) - Number(b.number) || (a.number < b.number ? -1 : a.number > b.number ? 1 : 0))
}

/**
 * Undoes filing a number: the payments it moved get their saved versions back, and any payment the
 * number rule filed since (a scan in between) is filed again by the rules from before.
 */
export function undoRefRule(txs: PTx[], moved: PTx[], number: string, prevRules: CategoryRule[]): PTx[] {
  const byId = new Map(moved.map((t) => [t.id, t]))
  return txs.map((t) => {
    const saved = byId.get(t.id)
    if (saved) return saved
    if (t.catSource !== 'ref' || refOf(t) !== number) return t
    const r = categorise(t, prevRules)
    return { ...t, categoryId: r.categoryId, catSource: r.source }
  })
}

/** Rules with a number rule for `number` first, replacing an earlier number rule for the same number. */
export function withRefRule(rules: CategoryRule[], number: string, categoryId: string, id: string): CategoryRule[] {
  const rule: CategoryRule = { id, kind: 'ref', value: number, label: `Reference ${number}`, categoryId }
  return [rule, ...rules.filter((r) => !(r.kind === 'ref' && r.value === number))]
}
