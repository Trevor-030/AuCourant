import { addDays, parseDate, toIso } from './format'
import type { Budget, PTx } from './personal-data'
import { totalsOf } from './personal-merge'

/**
 * Personal budget maths, pure so it runs under plain Node (scripts/test-insights.js).
 * The Java twin (Task 3) must agree with these semantics and field names.
 */

export type BudgetState = { spent: number; limit: number; left: number; share: number; daysLeft: number }

/** `YYYY-MM` of a `YYYY-MM-DD` date. */
export function monthOf(iso: string): string {
  return iso.slice(0, 7)
}

/** First and last day of a `YYYY-MM` month. */
export function monthRange(month: string): { from: string; to: string } {
  const [y, m] = month.split('-').map(Number)
  return { from: toIso(new Date(y, m - 1, 1)), to: toIso(new Date(y, m, 0)) }
}

function nextMonth(month: string): string {
  return monthOf(addDays(monthRange(month).to, 1))
}

function prevMonth(month: string): string {
  return monthOf(addDays(monthRange(month).from, -1))
}

/**
 * What a budget has used in a month. A category budget counts the category's money out as `totalsOf`
 * does (refunds reduce it, even a refund dated in a later month; fees are left out). The overall budget
 * (categoryId null) counts the money out of all payments plus their fees.
 * `refunds` must come from `refundsByPayment` over all payments.
 */
export function spentIn(b: Budget, txs: PTx[], refunds: Map<string, number>, month: string): number {
  const list = txs.filter((t) => monthOf(t.date) === month && (b.categoryId === null || t.categoryId === b.categoryId))
  const t = totalsOf(list, refunds)
  return b.categoryId === null ? t.moneyOut + t.fees : t.moneyOut
}

/**
 * The limit for a month. Without carry-over, or before `carryFrom`, it is `amount`. From `carryFrom` on, the first
 * month is `amount` and each later month is amount + max(0, last month's limit - last month's spent): unused money
 * compounds, overspending never shrinks a month.
 */
export function limitIn(b: Budget, txs: PTx[], refunds: Map<string, number>, month: string): number {
  if (!b.carryOver || b.carryFrom === null || month <= b.carryFrom) return b.amount
  let limit = b.amount
  for (let m = b.carryFrom; m < month; m = nextMonth(m)) {
    limit = b.amount + Math.max(0, limit - spentIn(b, txs, refunds, m))
  }
  return limit
}

/** Where a budget stands on `today`. `share` is a whole percent, rounded down. `daysLeft` counts today. */
export function budgetState(b: Budget, txs: PTx[], refunds: Map<string, number>, today: string): BudgetState {
  const month = monthOf(today)
  const spent = spentIn(b, txs, refunds, month)
  const limit = limitIn(b, txs, refunds, month)
  const lastDay = parseDate(monthRange(month).to).getDate()
  return {
    spent,
    limit,
    left: limit - spent,
    share: Math.floor((spent * 100) / limit),
    daysLeft: lastDay - parseDate(today).getDate() + 1,
  }
}

/**
 * A starting amount for a new budget: the mean spent in the last 3 full months (before this one) that have any
 * payment in the category (any payment at all for null), rounded up to GHS 10. Null when there is nothing to go on.
 */
export function suggestedAmount(categoryId: string | null, txs: PTx[], refunds: Map<string, number>, today: string): number | null {
  const thisMonth = monthOf(today)
  const months = new Set<string>()
  for (const t of txs) {
    const m = monthOf(t.date)
    if (m < thisMonth && (categoryId === null || t.categoryId === categoryId)) months.add(m)
  }
  const last = [...months].sort().reverse().slice(0, 3)
  if (last.length === 0) return null
  const probe: Budget = { id: '', categoryId, amount: 1, carryOver: false, carryFrom: null }
  const mean = last.reduce((s, m) => s + spentIn(probe, txs, refunds, m), 0) / last.length
  const rounded = Math.ceil(mean / 10) * 10
  return rounded > 0 ? rounded : null
}

/** A positive amount with at most 2 decimals; commas allowed. Anything else is null. */
export function parseAmount(text: string): number | null {
  const s = text.trim().replace(/,/g, '')
  if (!/^(\d+\.?\d{0,2}|\.\d{1,2})$/.test(s)) return null
  const n = Number(s)
  return n > 0 ? n : null
}

/**
 * A category merge: the source category's budget moves to the target when the target has none, and is
 * dropped when the target already has one. The overall budget (categoryId null) is never touched.
 */
export function mergeBudgets(budgets: Budget[], fromId: string, toId: string): Budget[] {
  const targetHasOne = budgets.some((b) => b.categoryId === toId)
  return budgets.flatMap((b) => {
    if (b.categoryId !== fromId) return [b]
    return targetHasOne ? [] : [{ ...b, categoryId: toId }]
  })
}

/**
 * Sets the budget for a category (null = overall): one budget per category, so an existing one is changed and keeps
 * its id; `newId` is used for a new one. Turning carry-over on records `monthOf(today)` as `carryFrom` (kept while it
 * stays on); turning it off clears it.
 */
export function upsertBudget(budgets: Budget[], categoryId: string | null, amount: number, carryOver: boolean, today: string, newId: string): Budget[] {
  const old = budgets.find((b) => b.categoryId === categoryId)
  const carryFrom = carryOver ? (old?.carryOver && old.carryFrom ? old.carryFrom : monthOf(today)) : null
  const next: Budget = { id: old?.id ?? newId, categoryId, amount, carryOver, carryFrom }
  return old ? budgets.map((b) => (b === old ? next : b)) : [...budgets, next]
}
