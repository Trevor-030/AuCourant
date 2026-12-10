import { addDays, weekdayOf } from './format'
import { budgetState, type BudgetState } from './budgets'
import type { Budget, PTx } from './personal-data'
import { refundsByPayment, totalsOf } from './personal-merge'

/**
 * The weekly report maths, pure so it runs under plain Node (scripts/test-insights.js).
 * Weeks run Monday to Sunday, as in periods.ts.
 */

/** `pct` is a whole percent; 'new' when last week was 0 and this week is not; null when both are 0. */
export type Change = { diff: number; pct: number | 'new' | null }

export type WeeklyReport = {
  from: string
  to: string
  moneyIn: number
  moneyOut: number
  fees: number
  inChange: Change
  outChange: Change
  feesChange: Change
  top: { categoryId: string | null; out: number; change: Change }[]
  budgets: { budget: Budget; state: BudgetState }[]
  largest: PTx | null
  waiting: number
}

/** The Monday of the week a date falls in. */
export function weekStart(iso: string): string {
  return addDays(iso, -((weekdayOf(iso) + 6) % 7))
}

export function change(now: number, before: number): Change {
  const diff = now - before
  if (before === 0) return { diff, pct: now === 0 ? null : 'new' }
  return { diff, pct: Math.round((diff * 100) / before) }
}

function within(txs: PTx[], from: string, to: string): PTx[] {
  return txs.filter((t) => t.date >= from && t.date <= to)
}

/** Largest money-out payment; ties go to the earliest date and time. */
function largestOf(list: PTx[]): PTx | null {
  let best: PTx | null = null
  for (const t of list) {
    if (t.direction !== 'out') continue
    if (!best || t.amount > best.amount) best = t
    else if (t.amount === best.amount && `${t.date} ${t.time}` < `${best.date} ${best.time}`) best = t
  }
  return best
}

/** Money out per category (null is Uncategorised), refunds applied. */
function outByCategory(list: PTx[], refunds: Map<string, number>): Map<string | null, number> {
  const groups = new Map<string | null, PTx[]>()
  for (const t of list) {
    const g = groups.get(t.categoryId)
    if (g) g.push(t)
    else groups.set(t.categoryId, [t])
  }
  const out = new Map<string | null, number>()
  for (const [k, g] of groups) out.set(k, totalsOf(g, refunds).moneyOut)
  return out
}

export function weeklyReport(txs: PTx[], budgets: Budget[], monday: string): WeeklyReport {
  const sunday = addDays(monday, 6)
  const refunds = refundsByPayment(txs)
  const week = within(txs, monday, sunday)
  const before = within(txs, addDays(monday, -7), addDays(monday, -1))
  const now = totalsOf(week, refunds)
  const prev = totalsOf(before, refunds)

  const thisOut = outByCategory(week, refunds)
  const prevOut = outByCategory(before, refunds)
  const top = [...thisOut]
    .filter(([, out]) => out > 0)
    .sort(([ka, a], [kb, b]) => b - a || (ka === kb ? 0 : ka === null ? 1 : kb === null ? -1 : ka < kb ? -1 : 1))
    .slice(0, 3)
    .map(([categoryId, out]) => ({ categoryId, out, change: change(out, prevOut.get(categoryId) ?? 0) }))

  return {
    from: monday,
    to: sunday,
    moneyIn: now.moneyIn,
    moneyOut: now.moneyOut,
    fees: now.fees,
    inChange: change(now.moneyIn, prev.moneyIn),
    outChange: change(now.moneyOut, prev.moneyOut),
    feesChange: change(now.fees, prev.fees),
    top,
    budgets: budgets.map((budget) => ({ budget, state: budgetState(budget, txs, refunds, sunday) })),
    largest: largestOf(week),
    waiting: txs.filter((t) => t.categoryId === null).length,
  }
}

/** Mondays of the weeks with a report, newest first: from the first payment's week to last week. */
export function reportWeeks(txs: PTx[], today: string): string[] {
  if (txs.length === 0) return []
  const first = weekStart(txs.reduce((m, t) => (t.date < m ? t.date : m), txs[0].date))
  const out: string[] = []
  for (let w = addDays(weekStart(today), -7); w >= first; w = addDays(w, -7)) out.push(w)
  return out
}
