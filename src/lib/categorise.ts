import { normalize } from './format'
import { REF_NUMBER, TYPE_CATEGORY, type CatSource, type CategoryRule, type PTx } from './personal-data'

/** The number a payment can be filed by: the whole reference of money out, when it is 1 to 6 digits. */
export function refOf(t: PTx): string | null {
  if (t.direction !== 'out' || !t.reference) return null
  const r = t.reference.trim()
  return REF_NUMBER.test(r) ? r : null
}

/**
 * The categoriser (architecture-personal.md). First match wins:
 *   1. number rule (the whole reference of money out), 2. person rule, 3. word rule (reference or
 *   shop name), 4. built-in type rule, 5. Uncategorised.
 * Explainable and offline. Rules only exist after the user confirms them.
 * Categoriser.java is the same for new payments; `npm run test:inbox` checks the two agree.
 */
export function categorise(t: PTx, rules: CategoryRule[]): { categoryId: string | null; source: CatSource | null } {
  const ref = refOf(t)
  const byRef = ref === null ? undefined : rules.find((r) => r.kind === 'ref' && r.value === ref)
  if (byRef) return { categoryId: byRef.categoryId, source: 'ref' }
  const person = rules.find((r) => r.kind === 'person' && r.value === t.personKey)
  if (person) return { categoryId: person.categoryId, source: 'person' }
  const text = normalize(`${t.reference ?? ''} ${t.name}`)
  const word = rules.find((r) => r.kind === 'word' && text.includes(normalize(r.value)))
  if (word) return { categoryId: word.categoryId, source: 'word' }
  const typed = TYPE_CATEGORY[t.kind]
  if (typed) return { categoryId: typed, source: 'type' }
  return { categoryId: null, source: null }
}

/** Re-runs the rules over every payment the user has not placed by hand. */
export function categoriseAll(list: PTx[], rules: CategoryRule[]): PTx[] {
  return list.map((t) => {
    if (t.catSource === 'manual') return t
    const r = categorise(t, rules)
    return r.categoryId === t.categoryId && r.source === t.catSource ? t : { ...t, categoryId: r.categoryId, catSource: r.source }
  })
}
