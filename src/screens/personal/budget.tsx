import { useEffect, useState } from 'react'
import { View } from 'react-native'
import { useApp } from '../../lib/store'
import { budgetState, parseAmount, suggestedAmount, type BudgetState } from '../../lib/budgets'
import { money, plural } from '../../lib/format'
import { NOTIFY_OFF_TEXT, askNotifications, notifyOffAction } from '../../lib/notify-permission'
import { NotifyNative } from '../../native/notify'
import { RADIUS, makeStyles, useTheme } from '../../theme'
import { Button, SwitchRow, T, TextField } from '../../ui/kit'
import { Sheet } from '../../ui/overlays'

/** What a budget is called: its category, or "All spending" for the overall one. */
export const OVERALL_NAME = 'All spending'

/**
 * How much of a month's budget is used: a bar and one line of text. Under 80% the bar is the normal colour, from 80%
 * to 99% the warning colour, from 100% the error colour; the text says "over" so colour is never the only signal.
 */
export function budgetText(state: BudgetState): string {
  const over = state.left < 0
  return `${money(state.spent)} of ${money(state.limit)} · ${over ? `${money(-state.left)} over` : `${money(state.left)} left`} · ${plural(state.daysLeft, 'day')} to go`
}

/** The same figures for a screen reader: commas instead of dots, and the budget's name first. */
export function budgetSpoken(label: string, state: BudgetState, thisMonth?: boolean): string {
  const left = state.left < 0 ? `${money(-state.left)} over` : `${money(state.left)} left`
  return `${label}: ${thisMonth ? 'This month, ' : ''}${money(state.spent)} of ${money(state.limit)}, ${left}, ${plural(state.daysLeft, 'day')} to go`
}

/**
 * `grouped`: inside a row that is already one accessible button, so the bar adds no focus stop of its own.
 * `label`: the spoken name when the bar draws none (the name is on the row above).
 * `thisMonth`: the screen shows another period, so the spoken label says these figures are for this month.
 */
export function BudgetBar({ name, label, state, grouped, thisMonth }: { name?: string; label?: string; state: BudgetState; grouped?: boolean; thisMonth?: boolean }) {
  const s = useStyles()
  const { c } = useTheme()
  const over = state.left < 0
  const fillColor = state.share >= 100 ? c.error : state.share >= 80 ? c.warning : c.accent
  const text = budgetText(state)
  const now = Math.min(100, state.share)
  return (
    <View
      accessible={!grouped}
      accessibilityRole={grouped ? undefined : 'progressbar'}
      accessibilityLabel={grouped ? undefined : budgetSpoken(label ?? name ?? 'Budget', state, thisMonth)}
      accessibilityValue={grouped ? undefined : { min: 0, max: 100, now }}
      style={s.bar}
    >
      {name != null && (
        <T w="medium" numberOfLines={1}>
          {name}
        </T>
      )}
      <View style={s.track}>
        <View style={[s.fill, { width: `${now > 0 ? Math.max(2, now) : 0}%`, backgroundColor: fillColor }]} />
      </View>
      <T v="sec" tone={over ? 'error' : 'fg2'} color={!over && state.share >= 80 ? c.warning : undefined} num>
        {text}
      </T>
    </View>
  )
}

/**
 * Set, change or remove the monthly budget for one category (null = all spending). Saving the first budget on real
 * messages, while Android has not been asked about notifications yet, shows the reason and then asks.
 */
export function BudgetSheet({ open, categoryId, onClose }: { open: boolean; categoryId: string | null; onClose: () => void }) {
  const s = useStyles()
  const { budgets, setBudget, removeBudget, categoryName, pTxs, refunds, today, dataSource, setNotify, notifyPrefs, notify } = useApp()
  const existing = budgets.find((b) => b.categoryId === categoryId)
  const [text, setText] = useState('')
  const [carry, setCarry] = useState(false)
  const [asking, setAsking] = useState(false)
  useEffect(() => {
    if (!open) return
    setText(existing ? (existing.amount % 1 === 0 ? String(existing.amount) : existing.amount.toFixed(2)) : '')
    setCarry(existing?.carryOver ?? false)
    // Only when the sheet opens.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [open, categoryId])

  const name = categoryId ? categoryName(categoryId) : OVERALL_NAME
  const amount = parseAmount(text)
  const suggestion = suggestedAmount(categoryId, pTxs, refunds, today)
  const invalid = text.trim() !== '' && amount === null

  const save = async () => {
    if (amount === null) return
    const first = budgets.length === 0
    setBudget(categoryId, amount, carry)
    onClose()
    // Notifications are for real messages only.
    if (first && dataSource === 'messages' && (await NotifyNative.status()) === 'ask') setAsking(true)
  }

  const askNow = async () => {
    setAsking(false)
    const granted = await askNotifications()
    if (granted && notifyPrefs.pNotifyCard === 'new') setNotify({ pNotifyCard: 'done' })
    if (!granted) notify(NOTIFY_OFF_TEXT, notifyOffAction)
  }

  return (
    <>
      <Sheet open={open} onClose={onClose} title={categoryId ? `Budget for ${name}` : `${name} budget`}>
        <TextField
          label="Amount each month (GHS)"
          value={text}
          onChange={setText}
          error={invalid ? 'Enter an amount above 0, with up to 2 decimals.' : null}
          helper={`${suggestion !== null ? `About ${money(suggestion)} a month lately. ` : ''}${categoryId ? '' : 'Counts money out and fees.'}`.trim() || undefined}
          keyboardType="decimal-pad"
          placeholder={suggestion !== null ? String(suggestion) : undefined}
          autoComplete="off"
          returnKeyType="done"
          onSubmitEditing={save}
        />
        {suggestion !== null && String(suggestion) !== text && (
          <Button variant="text" style={s.useSuggestion} onPress={() => setText(String(suggestion))}>
            {`Use ${money(suggestion)}`}
          </Button>
        )}
        <View style={s.switchBox}>
          <SwitchRow
            checked={carry}
            onChange={setCarry}
            label="Carry unused money to next month"
            sub="What you don't spend this month is added to next month's budget. Your budget starts again on the 1st of each month."
          />
        </View>
        <Button full style={[s.save, amount === null && s.disabled]} disabled={amount === null} onPress={save}>
          Save
        </Button>
        {existing && (
          <Button
            variant="text"
            tone="error"
            full
            style={s.removeBudget}
            onPress={() => {
              removeBudget(existing.id)
              onClose()
            }}
          >
            Remove budget
          </Button>
        )}
      </Sheet>
      <Sheet open={asking} onClose={() => setAsking(false)} title="Budget alerts">
        <T tone="fg2">AuCourant can tell you when a budget reaches 80% and when it is used up.</T>
        <Button full style={s.save} onPress={askNow}>
          Turn on alerts
        </Button>
        <Button variant="text" full style={s.remove} onPress={() => setAsking(false)}>
          Not now
        </Button>
      </Sheet>
    </>
  )
}

const useStyles = makeStyles((c) => ({
  bar: { gap: 8 },
  track: { height: 8, borderRadius: RADIUS.full, backgroundColor: c.inset, overflow: 'hidden' },
  fill: { height: 8, borderRadius: RADIUS.full },
  switchBox: { marginTop: 8, marginHorizontal: -16 },
  save: { marginTop: 16 },
  remove: { marginTop: 8 },
  removeBudget: { marginTop: 16 },
  useSuggestion: { alignSelf: 'flex-start' },
  disabled: { opacity: 0.5 },
}))
