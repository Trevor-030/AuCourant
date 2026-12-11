/**
 * Checks src/lib/budgets.ts and src/lib/weekly.ts (budget and weekly report maths) with plain Node.
 * The TypeScript is run straight from src/ with the project's own typescript package.
 * Every call these checks make to spentIn, limitIn and weeklyReport is also run through the Java twin
 * (native/android/java/com/aucourant/insights, via InsightsDump), along with the sample data, and the
 * results are compared to 2 decimals. Needs the JDK (JAVA_HOME or Android Studio's JBR).
 */
const { execFileSync } = require('child_process')
const fs = require('fs')
const os = require('os')
const path = require('path')
const ts = require('typescript')

require.extensions['.ts'] = (module, filename) => {
  const { outputText } = ts.transpileModule(fs.readFileSync(filename, 'utf8'), {
    fileName: filename,
    compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2022 },
  })
  module._compile(outputText, filename)
}

const lib = (f) => path.join(__dirname, '..', 'src', 'lib', f)
const B = require(lib('budgets.ts'))
const W = require(lib('weekly.ts'))
const { refundsByPayment } = require(lib('personal-merge.ts'))
const { money } = require(lib('format.ts'))
const { categoriseAll } = require(lib('categorise.ts'))
const { seedPersonalTxs, SEED_RULES, DEFAULT_CATEGORIES } = require(lib('personal-data.ts'))

// Record every direct call to the maths so the Java twin can be run over the same inputs afterwards.
const calls = []
for (const fn of ['spentIn', 'limitIn']) {
  const real = B[fn]
  B[fn] = (budget, txs, refunds, month) => {
    const result = real(budget, txs, refunds, month)
    calls.push({ fn, txs, budget, month, result })
    return result
  }
}
{
  const real = W.weeklyReport
  W.weeklyReport = (txs, budgets, monday) => {
    const result = real(txs, budgets, monday)
    calls.push({ fn: 'report', txs, budgets, monday, result })
    return result
  }
}

let passed = 0
const failures = []
function check(name, actual, expected) {
  const a = JSON.stringify(actual)
  const e = JSON.stringify(expected)
  if (a === e) passed++
  else failures.push(`${name}\n    expected ${e}\n    actual   ${a}`)
}

let n = 0
/** A payment with only what a check needs; the rest as a scan gives it. */
function tx(over) {
  n++
  return {
    id: 'p' + n,
    kind: 'sent',
    direction: 'out',
    amount: 100,
    fee: 0,
    balance: null,
    name: 'Person ' + n,
    phone: null,
    personKey: 'm:person ' + n,
    reference: null,
    date: '2026-12-10',
    time: '10:00',
    txId: String(48200000000 + n),
    raw: '',
    categoryId: null,
    catSource: null,
    refundOf: null,
    ...over,
  }
}

const food = (over = {}) => ({ id: 'b1', categoryId: 'food', amount: 800, carryOver: false, carryFrom: null, ...over })
const all = (txs) => refundsByPayment(txs)

// ---- spentIn ---------------------------------------------------------------------------
{
  const txs = [
    tx({ categoryId: 'food', amount: 500, fee: 5, date: '2026-12-02' }),
    tx({ categoryId: 'food', amount: 200, fee: 5, date: '2026-12-09', direction: 'in' }),
    tx({ categoryId: 'food', amount: 50, fee: 5, date: '2026-11-30' }),
  ]
  check('category spent', B.spentIn(food(), txs, all(txs), '2026-12'), 700 - 200)
}
{
  // Brief: out 500 + 200, fee 5 each, all out
  const txs = [
    tx({ categoryId: 'food', amount: 500, fee: 5, date: '2026-12-02' }),
    tx({ categoryId: 'food', amount: 200, fee: 5, date: '2026-12-09' }),
    tx({ categoryId: 'fun', amount: 40, fee: 0, date: '2026-12-09', direction: 'in' }),
  ]
  check('category spent excludes fees', B.spentIn(food(), txs, all(txs), '2026-12'), 700)
  check('overall spent adds fees', B.spentIn(food({ categoryId: null }), txs, all(txs), '2026-12'), 710)
}
{
  const paid = tx({ categoryId: 'food', amount: 500, date: '2026-12-02' })
  const back = tx({ direction: 'in', amount: 200, refundOf: paid.id, date: '2027-01-03' })
  const txs = [paid, back]
  check('later refund reduces December', B.spentIn(food(), txs, all(txs), '2026-12'), 300)
}
{
  // Brief scenario: 500 + 200 out in December (700), then a 200 refund dated 2027-01-03 of the 200 payment.
  const a = tx({ categoryId: 'food', amount: 500, fee: 5, date: '2026-12-02' })
  const b = tx({ categoryId: 'food', amount: 200, fee: 5, date: '2026-12-09' })
  const back = tx({ direction: 'in', amount: 200, refundOf: b.id, date: '2027-01-03' })
  check('December before refund', B.spentIn(food(), [a, b], all([a, b]), '2026-12'), 700)
  check('later refund brings December to 500', B.spentIn(food(), [a, b, back], all([a, b, back]), '2026-12'), 500)
}
{
  const paid = tx({ categoryId: 'food', amount: 500, date: '2026-12-02' })
  const txs = [paid, tx({ direction: 'in', amount: 200, refundOf: 'p-missing', date: '2026-12-05' })]
  check('refund of unknown payment ignored', B.spentIn(food(), txs, all(txs), '2026-12'), 500)
}

// ---- limitIn ---------------------------------------------------------------------------
{
  const nov = (spent) => [tx({ categoryId: 'food', amount: spent, date: '2026-11-15' })]
  const b = food({ carryOver: true, carryFrom: '2026-11' })
  let t = nov(600)
  check('carry unused', B.limitIn(b, t, all(t), '2026-12'), 1000)
  t = nov(900)
  check('carry overspend not subtracted', B.limitIn(b, t, all(t), '2026-12'), 800)
  check('carry first month is amount', B.limitIn(b, t, all(t), '2026-11'), 800)
  check('before carryFrom is amount', B.limitIn(b, t, all(t), '2026-10'), 800)
  t = nov(600)
  check('carry off ignores history', B.limitIn(food(), t, all(t), '2026-12'), 800)
  check('carry off with carryFrom null', B.limitIn(food({ carryOver: true }), t, all(t), '2026-12'), 800)
  // compounding: Nov spent 600 -> Dec limit 1000; Dec spent 300 -> Jan limit 800 + 700
  t = [...nov(600), tx({ categoryId: 'food', amount: 300, date: '2026-12-15' })]
  check('carry compounds', B.limitIn(b, t, all(t), '2027-01'), 1500)
  // year change
  check('carry across years', B.limitIn(b, t, all(t), '2027-03'), 3100)
}

// ---- change, weekStart, parseAmount, month helpers ---------------------------------------
check('change new', W.change(120, 0), { diff: 120, pct: 'new' })
check('change none', W.change(0, 0).pct, null)
check('change up', W.change(640, 520).pct, 23)
check('change down', W.change(95, 100).pct, -5)
check('change to zero', W.change(0, 50), { diff: -50, pct: -100 })
check('weekStart Sunday', W.weekStart('2026-12-13'), '2026-12-07')
check('weekStart Monday', W.weekStart('2026-12-07'), '2026-12-07')
check('weekStart Wednesday', W.weekStart('2026-12-09'), '2026-12-07')
check('monthOf', B.monthOf('2026-12-31'), '2026-12')
check('monthRange', B.monthRange('2026-12'), { from: '2026-12-01', to: '2026-12-31' })
check('monthRange leap', B.monthRange('2028-02'), { from: '2028-02-01', to: '2028-02-29' })

// ---- merging and setting budgets ---------------------------------------------------------
{
  const bud = (id, categoryId, amount = 100, carryOver = false, carryFrom = null) => ({ id, categoryId, amount, carryOver, carryFrom })
  check('merge: only source moves', B.mergeBudgets([bud('b1', 'a')], 'a', 'b'), [bud('b1', 'b')])
  check('merge: both, source dropped', B.mergeBudgets([bud('b1', 'a', 50), bud('b2', 'b', 70)], 'a', 'b'), [bud('b2', 'b', 70)])
  check('merge: only target kept', B.mergeBudgets([bud('b2', 'b')], 'a', 'b'), [bud('b2', 'b')])
  check('merge: others untouched', B.mergeBudgets([bud('b0', null), bud('b3', 'c')], 'a', 'b'), [bud('b0', null), bud('b3', 'c')])
  check('merge: overall budget is not a category', B.mergeBudgets([bud('b0', null)], 'a', 'b'), [bud('b0', null)])
  const once = B.upsertBudget([], 'food', 300, false, '2026-12-10', 'b1')
  check('upsert: new', once, [bud('b1', 'food', 300)])
  const twice = B.upsertBudget(once, 'food', 450, false, '2026-12-10', 'b2')
  check('upsert twice: one budget, same id', twice, [bud('b1', 'food', 450)])
  const on = B.upsertBudget(twice, 'food', 450, true, '2026-12-10', 'b3')
  check('upsert: carry on sets carryFrom', on, [bud('b1', 'food', 450, true, '2026-12')])
  const keep = B.upsertBudget(on, 'food', 500, true, '2027-01-05', 'b4')
  check('upsert: carry stays on keeps carryFrom', keep, [bud('b1', 'food', 500, true, '2026-12')])
  check('upsert: carry off clears carryFrom', B.upsertBudget(keep, 'food', 500, false, '2027-01-05', 'b5'), [bud('b1', 'food', 500, false, null)])
  check('upsert: overall is its own', B.upsertBudget(once, null, 900, false, '2026-12-10', 'b6'), [bud('b1', 'food', 300), bud('b6', null, 900)])
}

for (const [text, want] of [['0', null], ['', null], ['abc', null], ['-5', null], ['1.234', null], ['1,200.50', 1200.5], ['25', 25], ['0.5', 0.5], ['  40 ', 40]])
  check('parseAmount ' + JSON.stringify(text), B.parseAmount(text), want)

// ---- budgetState -----------------------------------------------------------------------
{
  const txs = [tx({ categoryId: 'food', amount: 640, date: '2026-12-05' })]
  const s = B.budgetState(food(), txs, all(txs), '2026-12-20')
  check('budgetState', { spent: s.spent, limit: s.limit, left: s.left, share: s.share, daysLeft: s.daysLeft }, { spent: 640, limit: 800, left: 160, share: 80, daysLeft: 12 })
  const over = [tx({ categoryId: 'food', amount: 900, date: '2026-12-05' })]
  const o = B.budgetState(food(), over, all(over), '2026-12-31')
  check('over budget', { left: o.left, share: o.share, daysLeft: o.daysLeft }, { left: -100, share: 112, daysLeft: 1 })
  const j = [tx({ categoryId: 'food', amount: 799.99, date: '2026-12-05' })]
  check('share floors', B.budgetState(food(), j, all(j), '2026-12-06').share, 99)
}

// ---- suggestedAmount -------------------------------------------------------------------
{
  const txs = [
    tx({ categoryId: 'food', amount: 610, date: '2026-09-10' }),
    tx({ categoryId: 'food', amount: 700, date: '2026-10-10' }),
    tx({ categoryId: 'food', amount: 820, date: '2026-11-10' }),
    tx({ categoryId: 'food', amount: 5000, date: '2026-12-02' }),
    tx({ categoryId: 'food', amount: 9000, date: '2026-06-10' }),
  ]
  check('suggest mean', B.suggestedAmount('food', txs, all(txs), '2026-12-10'), 710)
  check('suggest none', B.suggestedAmount('food', [], all([]), '2026-12-10'), null)
  check('suggest other category none', B.suggestedAmount('fun', txs, all(txs), '2026-12-10'), null)
  const r = [tx({ categoryId: 'food', amount: 101, date: '2026-11-10' })]
  check('suggest rounds up to 10', B.suggestedAmount('food', r, all(r), '2026-12-10'), 110)
  const gap = [
    tx({ categoryId: 'food', amount: 100, date: '2026-05-10' }),
    tx({ categoryId: 'food', amount: 200, date: '2026-08-10' }),
    tx({ categoryId: 'food', amount: 300, date: '2026-11-10' }),
  ]
  check('suggest skips empty months', B.suggestedAmount('food', gap, all(gap), '2026-12-10'), 200)
}

// ---- weeklyReport ----------------------------------------------------------------------
{
  const mon = '2026-12-07'
  const txs = [
    tx({ amount: 300, fee: 3, categoryId: 'food', date: '2026-12-07', time: '09:00' }),
    tx({ amount: 300, fee: 3, categoryId: 'food', date: '2026-12-09', time: '08:00' }),
    tx({ amount: 100, categoryId: 'fun', date: '2026-12-13', time: '23:00' }),
    tx({ amount: 50, categoryId: null, date: '2026-12-10' }),
    tx({ amount: 500, direction: 'in', date: '2026-12-08' }),
    tx({ amount: 200, categoryId: 'food', date: '2026-12-02' }),
    tx({ amount: 100, direction: 'in', date: '2026-12-01' }),
    tx({ amount: 999, categoryId: 'food', date: '2026-12-14' }),
  ]
  const r = W.weeklyReport(txs, [food()], mon)
  check('week range', [r.from, r.to], ['2026-12-07', '2026-12-13'])
  check('week totals', [r.moneyIn, r.moneyOut, r.fees], [500, 750, 6])
  check('week changes', [r.inChange, r.outChange, r.feesChange], [
    { diff: 400, pct: 400 },
    { diff: 550, pct: 275 },
    { diff: 6, pct: 'new' },
  ])
  check('top order', r.top.map((t) => [t.categoryId, t.out]), [['food', 600], ['fun', 100], [null, 50]])
  check('top change', r.top.map((t) => t.change), [{ diff: 400, pct: 200 }, { diff: 100, pct: 'new' }, { diff: 50, pct: 'new' }])
  check('week budget state', [r.budgets.length, r.budgets[0].state.spent, r.budgets[0].state.daysLeft], [1, 1799, 19])
  check('week largest', r.largest.amount, 300)
  check('week largest earliest', r.largest.time, '09:00')
  check('week waiting', r.waiting, 3)
}
{
  const r = W.weeklyReport([], [], '2026-12-07')
  check('empty week', [r.moneyIn, r.moneyOut, r.largest, r.top, r.waiting, r.outChange.pct], [0, 0, null, [], 0, null])
}
{
  const txs = [tx({ amount: 10, date: '2026-11-18' }), tx({ amount: 10, date: '2026-12-09' })]
  check('reportWeeks', W.reportWeeks(txs, '2026-12-10'), ['2026-11-30', '2026-11-23', '2026-11-16'])
  check('reportWeeks on Monday', W.reportWeeks(txs, '2026-12-07'), ['2026-11-30', '2026-11-23', '2026-11-16'])
  check('reportWeeks none', W.reportWeeks([], '2026-12-10'), [])
  check('reportWeeks first week is this week', W.reportWeeks([txs[1]], '2026-12-10'), [])
}

// ---- Agreement with the Java twin ---------------------------------------------------------
{
  // The sample data (categorised as the app does) with an overall budget and two category budgets, every month and every week.
  const seed = categoriseAll(seedPersonalTxs(), SEED_RULES)
  const first = seed.reduce((m, t) => (t.date < m ? t.date : m), seed[0].date)
  const last = seed.reduce((m, t) => (t.date > m ? t.date : m), seed[0].date)
  const months = []
  for (let m = B.monthOf(first); m <= B.monthOf(last); m = B.monthOf(require(lib('format.ts')).addDays(B.monthRange(m).to, 1))) months.push(m)
  const ids = DEFAULT_CATEGORIES.map((c) => c.id)
  const seedBudgets = [
    { id: 's0', categoryId: null, amount: 3000, carryOver: true, carryFrom: months[0] },
    { id: 's1', categoryId: ids[0], amount: 800.5, carryOver: false, carryFrom: null },
    { id: 's2', categoryId: ids[1], amount: 150, carryOver: true, carryFrom: months[0] },
  ]
  const refunds = refundsByPayment(seed)
  for (const b of seedBudgets)
    for (const m of months) {
      B.spentIn(b, seed, refunds, m)
      B.limitIn(b, seed, refunds, m)
    }
  for (const monday of [...W.reportWeeks(seed, require(lib('format.ts')).addDays(last, 7)), W.weekStart(last)]) W.weeklyReport(seed, seedBudgets, monday)
  check('sample data has payments and months', [seed.length > 50, months.length >= 2], [true, true])
}
for (const v of [0, 5, -5, 640, 1234.5, 1234567.891, 0.005, 1.005, 0.125, -0.001, 999.995, 100000, 20.1])
  calls.push({ fn: 'money', value: v, result: money(v) })

const javaHome = [process.env.JAVA_HOME, 'C:\\Program Files\\Android\\Android Studio\\jbr'].filter(Boolean).find((h) => fs.existsSync(path.join(h, 'bin')))
const bin = (tool) => (javaHome ? path.join(javaHome, 'bin', tool) : tool)
const javaFiles = (dir) =>
  fs.readdirSync(dir, { withFileTypes: true }).flatMap((e) => (e.isDirectory() ? javaFiles(path.join(dir, e.name)) : e.name.endsWith('.java') ? [path.join(dir, e.name)] : []))
const root = path.join(__dirname, '..')
const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'aucourant-insights-'))
let javaOut = null
try {
  const java = path.join(root, 'native/android/java/com/aucourant')
  execFileSync(bin('javac'), ['-d', dir, ...javaFiles(path.join(java, 'sorting')), ...javaFiles(path.join(java, 'parser')), ...javaFiles(path.join(java, 'insights')), path.join(root, 'native/android/test/com/aucourant/insights/InsightsDump.java')], { stdio: 'inherit' })
  const file = path.join(dir, 'in.json')
  fs.writeFileSync(file, JSON.stringify({ calls: calls.map(({ result, ...c }) => c) }), 'utf8')
  javaOut = JSON.parse(execFileSync(bin('java'), ['-cp', dir, 'com.aucourant.insights.InsightsDump', file], { encoding: 'utf8', maxBuffer: 256 * 1024 * 1024 }))
} catch (e) {
  failures.push('Java insights did not run: ' + (e.message || e))
} finally {
  fs.rmSync(dir, { recursive: true, force: true })
}

/** Numbers to 2 decimals, a report reduced to what InsightsDump prints (budget and largest payment by id). */
const round = (v) => (typeof v === 'number' ? Math.round(v * 100) / 100 : Array.isArray(v) ? v.map(round) : v && typeof v === 'object' ? Object.fromEntries(Object.entries(v).map(([k, x]) => [k, round(x)])) : v)
const shape = (r) => ({ ...JSON.parse(JSON.stringify(r)), largest: r.largest ? r.largest.id : null, budgets: r.budgets.map((x) => ({ budget: x.budget.id, state: x.state })) })
if (javaOut) {
  const counts = { spentIn: 0, limitIn: 0, report: 0, money: 0 }
  calls.forEach((c, i) => {
    counts[c.fn]++
    const ts = c.fn === 'report' ? shape(c.result) : c.result
    check(`Java agrees: ${c.fn} #${counts[c.fn]}`, round(javaOut[i]), round(ts))
  })
  console.log(`java agreement: ${calls.length} calls (${Object.entries(counts).map(([k, v]) => v + ' ' + k).join(', ')})`)
}

console.log(`${passed} passed, ${failures.length} failed`)
for (const f of failures) console.log('FAIL ' + f)
if (failures.length) process.exitCode = 1
