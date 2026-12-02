/**
 * Checks src/lib/ref-suggest.ts (Personal: numbers in references worth filing) with plain Node.
 * The TypeScript is run straight from src/ with the project's own typescript package.
 */
const fs = require('fs')
const path = require('path')
const ts = require('typescript')

require.extensions['.ts'] = (module, filename) => {
  const { outputText } = ts.transpileModule(fs.readFileSync(filename, 'utf8'), {
    fileName: filename,
    compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2022 },
  })
  module._compile(outputText, filename)
}

const lib = (name) => require(path.join(__dirname, '..', 'src', 'lib', name + '.ts'))
const { refSuggestions } = lib('ref-suggest')

let passed = 0
const failures = []
function check(name, actual, expected) {
  const a = JSON.stringify(actual)
  const e = JSON.stringify(expected)
  if (a === e) passed++
  else failures.push(`${name}\n    expected ${e}\n    actual   ${a}`)
}

let n = 0
/** A money-out payment with no category, unless `over` says otherwise. */
function tx(over = {}) {
  n++
  const direction = over.direction ?? 'out'
  return {
    id: 'p' + n,
    kind: direction === 'in' ? 'received' : 'sent',
    direction,
    amount: 100,
    fee: 0,
    balance: null,
    name: 'Person ' + n,
    phone: '054 555 01' + String(n).padStart(2, '0'),
    personKey: '05455501' + String(n).padStart(2, '0'),
    reference: null,
    date: '2026-11-10',
    time: '10:00',
    txId: String(48200000000 + n),
    raw: '',
    categoryId: null,
    catSource: null,
    refundOf: null,
    ...over,
  }
}
const many = (count, over) => Array.from({ length: count }, () => tx(over))
const rule = (value) => ({ id: 'r' + value, kind: 'ref', value, label: 'Reference ' + value, categoryId: 'food' })

// ---- Which numbers are suggested --------------------------------------------------------

check('two payments with the same number', refSuggestions(many(2, { reference: '1' }), [], []), [{ number: '1', count: 2 }])
check('one payment is not enough', refSuggestions(many(1, { reference: '1' }), [], []), [])
check('a payment with a category does not count', refSuggestions([tx({ reference: '1' }), tx({ reference: '1', categoryId: 'food', catSource: 'manual' })], [], []), [])
check(
  'most payments first',
  refSuggestions([...many(3, { reference: '1' }), ...many(5, { reference: '2' })], [], []).map((s) => s.number),
  ['2', '1'],
)
check('a tie goes by number', refSuggestions([...many(2, { reference: '3' }), ...many(2, { reference: '2' })], [], []).map((s) => s.number), ['2', '3'])
check('a tie goes by value, not text', refSuggestions([...many(2, { reference: '10' }), ...many(2, { reference: '2' })], [], []).map((s) => s.number), ['2', '10'])
check(
  'a payment the user left Uncategorised on purpose does not count',
  refSuggestions([tx({ reference: '1' }), tx({ reference: '1', catSource: 'manual' })], [], []),
  [],
)
check('a number with a rule is left out', refSuggestions(many(2, { reference: '1' }), [rule('1')], []), [])
check('a number the user said no to is left out', refSuggestions(many(2, { reference: '1' }), [], ['1']), [])
check(
  '01 and 1 are different numbers',
  refSuggestions([...many(2, { reference: '01' }), ...many(2, { reference: '1' })], [], []).map((s) => s.number),
  ['01', '1'],
)
check('spaces around the number are ignored', refSuggestions([tx({ reference: ' 1' }), tx({ reference: '1 ' })], [], []), [{ number: '1', count: 2 }])
check('money in is left out', refSuggestions(many(2, { reference: '1', direction: 'in' }), [], []), [])
check('words are left out', refSuggestions(many(2, { reference: 'fuel' }), [], []), [])
check('seven digits are left out', refSuggestions(many(2, { reference: '1234567' }), [], []), [])
check('no reference is left out', refSuggestions(many(2, { reference: null }), [], []), [])

// ---- Filing a number --------------------------------------------------------------------

const { withRefRule } = lib('ref-suggest')
const { categoriseAll } = lib('categorise')
const person = { id: 'rp', kind: 'person', value: 'kofi', label: 'Kofi', categoryId: 'family' }
const old1 = { id: 'rold', kind: 'ref', value: '1', label: 'Reference 1', categoryId: 'rent' }

const added = withRefRule([person], '1', 'food', 'r1')
check('the number rule goes first', added.map((r) => r.id), ['r1', 'rp'])
check('the number rule reads Reference N', added[0], { id: 'r1', kind: 'ref', value: '1', label: 'Reference 1', categoryId: 'food' })
check('a number rule for the same number is replaced', withRefRule([old1, person], '1', 'food', 'r1').map((r) => r.id), ['r1', 'rp'])
check('a rule for another number stays', withRefRule([{ ...old1, value: '2' }], '1', 'food', 'r1').map((r) => r.id), ['r1', 'rold'])

// File then undo: payments go back to exactly what they were.
const before = [
  tx({ reference: '1' }),
  tx({ reference: '1', personKey: 'kofi', categoryId: 'family', catSource: 'person' }),
  tx({ reference: '1', categoryId: 'rent', catSource: 'manual' }),
  tx({ reference: '2' }),
]
const filed = categoriseAll(before, withRefRule([person], '1', 'food', 'r1'))
check('filing moves the number’s payments', filed.map((t) => t.categoryId), ['food', 'food', 'rent', null])
const changed = before.filter((t, i) => filed[i] !== t)
check('only the moved payments are kept for undo', changed.map((t) => t.id), [before[0].id, before[1].id])
const byId = new Map(changed.map((t) => [t.id, t]))
check('undo gives back the payments exactly', filed.map((t) => byId.get(t.id) ?? t), before)

check(
  'the count is every payment filing would move, not only uncategorised ones',
  refSuggestions([...many(2, { reference: '1' }), tx({ reference: '1', categoryId: 'family', catSource: 'person' })], [], []),
  [{ number: '1', count: 3 }],
)
check(
  'a payment filed by hand is not in the count',
  refSuggestions([...many(2, { reference: '1' }), tx({ reference: '1', categoryId: 'rent', catSource: 'manual' })], [], []),
  [{ number: '1', count: 2 }],
)
check(
  'payments already in other categories alone do not make a suggestion',
  refSuggestions([tx({ reference: '1' }), tx({ reference: '1', categoryId: 'family', catSource: 'person' })], [], []),
  [],
)

// Undo after a payment with the number arrived in between: it goes back too.
const { undoRefRule } = lib('ref-suggest')
const prevRules = [person]
const arrived = tx({ reference: '1', categoryId: 'food', catSource: 'ref' })
const arrivedKofi = tx({ reference: '1', personKey: 'kofi', categoryId: 'food', catSource: 'ref' })
const other = tx({ reference: '2', categoryId: 'rent', catSource: 'ref' })
const undone = undoRefRule([...filed, arrived, arrivedKofi, other], changed, '1', prevRules)
check('undo gives back the moved payments', undone.slice(0, 4), before)
check('undo also takes back a payment the rule filed since', undone[4], { ...arrived, categoryId: null, catSource: null })
check('undo files a payment the rule filed since by the rules before', undone[5], { ...arrivedKofi, categoryId: 'family', catSource: 'person' })
check('undo leaves another number alone', undone[6], other)
const oldRule = { ...old1 }
const undoneOld = undoRefRule([arrived], [], '1', [oldRule])
check('undo puts a payment back under the number rule it replaced', undoneOld[0], { ...arrived, categoryId: 'rent', catSource: 'ref' })

console.log(`${passed} passed, ${failures.length} failed`)
for (const f of failures) console.log('FAIL ' + f)
if (failures.length) process.exitCode = 1
