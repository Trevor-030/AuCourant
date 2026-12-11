import { useMemo } from 'react'
import { View } from 'react-native'
import { useApp } from '../../lib/store'
import { addDays, dayMonth, money, plural } from '../../lib/format'
import { reportWeeks, weeklyReport, type Change } from '../../lib/weekly'
import { makeStyles, useTheme } from '../../theme'
import { AppBar, Button, EmptyState, IconButton, Row, SectionTitle, Surface, T } from '../../ui/kit'
import { CalendarBlankIcon, CaretLeftIcon, CaretRightIcon } from '../../ui/icons'
import { Body } from '../../ui/layout'
import { BudgetBar, OVERALL_NAME, budgetSpoken } from './budget'

/** "7 Dec to 13 Dec" */
export const weekRange = (monday: string) => `${dayMonth(monday)} to ${dayMonth(addDays(monday, 6))}`

/**
 * The change line under a total: `▲ GHS 120.00 (+23%)`, `▼ GHS 5.00 (−5%)`, `New this week`, or nothing when both weeks were 0.
 * Spending rises get no colour: the text is the secondary colour.
 */
export function changeText(ch: Change): string | null {
  if (ch.pct === null) return null
  if (ch.pct === 'new') return 'New this week'
  if (ch.diff === 0) return 'No change from the week before'
  const pct = ch.pct > 0 ? `+${ch.pct}%` : ch.pct < 0 ? `−${Math.abs(ch.pct)}%` : '0%'
  return `${ch.diff > 0 ? '▲' : '▼'} ${money(Math.abs(ch.diff))} (${pct})`
}

/** What a screen reader says for a change line: the arrows and the minus sign are not words. */
function changeSpoken(ch: Change): string {
  if (ch.pct === null) return ''
  if (ch.pct === 'new') return 'new this week'
  if (ch.diff === 0) return 'no change from the week before'
  return `${ch.diff > 0 ? 'up' : 'down'} ${money(Math.abs(ch.diff))}, ${Math.abs(ch.pct)} percent, from the week before`
}

function ChangeLine({ ch }: { ch: Change }) {
  const text = changeText(ch)
  if (!text) return null
  return (
    <T v="sec" tone="fg2" num accessibilityLabel={changeSpoken(ch)}>
      {text}
    </T>
  )
}

/** A total with its change line under it. */
function TotalRow({ title, amount, ch }: { title: string; amount: number; ch: Change }) {
  const s = useStyles()
  return (
    <View style={s.total} accessible accessibilityLabel={`${title} ${money(amount)}. ${changeSpoken(ch)}`}>
      <View style={s.between}>
        <T>{title}</T>
        <T num w="medium">
          {money(amount)}
        </T>
      </View>
      <View style={s.right}>
        <ChangeLine ch={ch} />
      </View>
    </View>
  )
}

/** One week, Monday to Sunday, against the week before. Arrows step through the weeks that have a report. */
export function WeeklyReportScreen({ week }: { week: string }) {
  const s = useStyles()
  const { c } = useTheme()
  const { back, replace, push, setTab, setPFilters, pTxs, budgets, today, categoryName, personName } = useApp()
  const weeks = reportWeeks(pTxs, today)
  const older = weeks.find((w) => w < week) ?? null
  const newer = [...weeks].reverse().find((w) => w > week) ?? null
  const go = (w: string | null) => w && replace({ name: 'weekly-report', week: w })
  const r = weeklyReport(pTxs, budgets, week)
  const count = pTxs.filter((t) => t.date >= r.from && t.date <= r.to).length
  const sortThem = () => {
    setPFilters({ inPeriod: false, dir: null, categoryId: 'none', personKey: null, query: '' })
    setTab('transactions')
  }

  return (
    <>
      <AppBar title="Weekly report" onBack={back} />
      <Body padBottom={32}>
        <View style={s.head}>
          <IconButton label="Earlier week" icon={CaretLeftIcon} onPress={() => go(older)} disabled={!older} />
          <T w="medium" num style={s.range} accessibilityRole="header" accessibilityLabel={`Week of ${weekRange(week)}`} numberOfLines={1}>
            {weekRange(week)}
          </T>
          <IconButton label="Later week" icon={CaretRightIcon} onPress={() => go(newer)} disabled={!newer} tipAlign="end" />
        </View>
        <T v="sec" tone="fg2" style={s.caption}>
          Changes are against the week before.
        </T>

        {count === 0 ? (
          <T tone="fg2" style={s.none}>
            No payments this week.
          </T>
        ) : (
          <View style={{ gap: 24 }}>
            <Surface divided>
              <TotalRow title="Money in" amount={r.moneyIn} ch={r.inChange} />
              <TotalRow title="Money out" amount={r.moneyOut} ch={r.outChange} />
              <TotalRow title="Fees" amount={r.fees} ch={r.feesChange} />
            </Surface>

            {r.top.length > 0 && (
              <View>
                <SectionTitle>Top categories by money out</SectionTitle>
                <Surface divided>
                  {r.top.map((t) => {
                    const text = changeText(t.change)
                    return (
                      <View key={t.categoryId ?? 'none'} style={s.total} accessible accessibilityLabel={`${categoryName(t.categoryId)} ${money(t.out)}. ${changeSpoken(t.change)}`}>
                        <View style={s.between}>
                          <T numberOfLines={1} style={{ flex: 1 }} tone={t.categoryId ? 'fg' : 'fg2'}>
                            {categoryName(t.categoryId)}
                          </T>
                          <T num w="medium">
                            {money(t.out)}
                          </T>
                        </View>
                        {text && (
                          <View style={s.right}>
                            <ChangeLine ch={t.change} />
                          </View>
                        )}
                      </View>
                    )
                  })}
                </Surface>
              </View>
            )}

            {r.budgets.length > 0 && (
              <View>
                <SectionTitle>Budgets</SectionTitle>
                <T v="sec" tone="fg2" style={{ marginBottom: 8 }}>
                  As of {dayMonth(r.to)}
                </T>
                <Surface style={s.budgets}>
                  {r.budgets.map(({ budget, state }) => {
                    const name = budget.categoryId ? categoryName(budget.categoryId) : OVERALL_NAME
                    return (
                      <View key={budget.id} accessible accessibilityLabel={budgetSpoken(name, state)}>
                        <BudgetBar name={name} state={state} grouped />
                      </View>
                    )
                  })}
                </Surface>
              </View>
            )}

            {r.largest && (
              <View>
                <SectionTitle>Largest payment</SectionTitle>
                <Surface>
                  <Row
                    title={personName(r.largest.personKey)}
                    sub={`${dayMonth(r.largest.date)}, ${r.largest.time} · ${categoryName(r.largest.categoryId)}`}
                    end={money(r.largest.amount)}
                    trailing={<CaretRightIcon size={20} color={c.fg2} />}
                    onPress={() => push({ name: 'tx', id: r.largest!.id })}
                  />
                </Surface>
              </View>
            )}

            {r.waiting > 0 && (
              <Surface>
                <View style={s.waiting}>
                  <T style={{ flex: 1 }}>{`${plural(r.waiting, 'payment')} ${r.waiting === 1 ? 'needs' : 'need'} a category`}</T>
                  <Button variant="secondary" onPress={sortThem}>
                    Categorise now
                  </Button>
                </View>
              </Surface>
            )}
          </View>
        )}
        <Button variant="text" style={s.past} onPress={() => push({ name: 'past-reports' })}>
          Past reports
        </Button>
      </Body>
    </>
  )
}

/** Every week that has a report, newest first, with its money out. */
export function PastReports() {
  const { back, push, pTxs, today } = useApp()
  const { c } = useTheme()
  const rows = useMemo(() => reportWeeks(pTxs, today).map((w) => ({ w, out: weeklyReport(pTxs, [], w).moneyOut })), [pTxs, today])
  return (
    <>
      <AppBar title="Past reports" onBack={back} />
      <Body padBottom={32}>
        {rows.length === 0 ? (
          <EmptyState icon={CalendarBlankIcon} title="No reports yet" body="A report is ready once a full week has passed since your first payment." action="Go back" onAction={back} />
        ) : (
          <Surface divided>
            {rows.map(({ w, out }) => (
              <Row
                key={w}
                title={weekRange(w)}
                sub="Money out"
                end={money(out)}
                trailing={<CaretRightIcon size={20} color={c.fg2} />}
                onPress={() => push({ name: 'weekly-report', week: w })}
              />
            ))}
          </Surface>
        )}
      </Body>
    </>
  )
}

const useStyles = makeStyles(() => ({
  head: { flexDirection: 'row', alignItems: 'center', gap: 8, marginBottom: 16 },
  range: { flex: 1, textAlign: 'center' },
  past: { alignSelf: 'flex-start', marginTop: 16, marginLeft: -12 },
  none: { textAlign: 'center', paddingVertical: 32 },
  caption: { marginBottom: 16, marginTop: -8 },
  total: { paddingHorizontal: 16, paddingVertical: 12, gap: 2 },
  between: { flexDirection: 'row', alignItems: 'baseline', justifyContent: 'space-between', gap: 12 },
  right: { alignItems: 'flex-end' },
  budgets: { padding: 16, gap: 16 },
  waiting: { flexDirection: 'row', alignItems: 'center', gap: 12, padding: 16 },
}))
