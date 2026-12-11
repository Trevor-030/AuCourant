import { useCallback, useEffect, useState } from 'react'
import { AppState, View } from 'react-native'
import { useApp } from '../lib/store'
import { DAYS } from '../lib/format'
import { askNotifications } from '../lib/notify-permission'
import { NotifyNative, type NotifyStatus } from '../native/notify'
import { makeStyles, useTheme } from '../theme'
import { CaretRightIcon } from '../ui/icons'
import { AppBar, Button, RadioRow, Row, SectionLabel, Surface, SwitchRow, T } from '../ui/kit'
import { Body } from '../ui/layout'
import { Sheet } from '../ui/overlays'
import { PickerField, TimeField } from '../ui/pickers'

/** Monday first, as the report weeks run; `weeklyDay` is 1 = Monday to 7 = Sunday. */
const DAY_NAMES = [1, 2, 3, 4, 5, 6, 7].map((d) => ({ day: d, name: DAYS[d % 7] }))

/** Personal only (Settings shows the row only for Personal): what AuCourant tells you about, and when. */
export function Notifications() {
  const s = useStyles()
  const { c } = useTheme()
  const { back, push, notifyPrefs, setNotify } = useApp()
  const [status, setStatus] = useState<NotifyStatus>('granted')
  const [dayOpen, setDayOpen] = useState(false)
  const weeklyOn = notifyPrefs.notifyWeekly

  const refresh = useCallback(() => {
    NotifyNative.status().then(setStatus)
  }, [])
  // On opening and whenever the user comes back from Android's settings.
  useEffect(() => {
    refresh()
    const sub = AppState.addEventListener('change', (st) => st === 'active' && refresh())
    return () => sub.remove()
  }, [refresh])

  const turnOn = async () => {
    await askNotifications()
    refresh()
  }

  return (
    <>
      <AppBar title="Notifications" onBack={back} />
      <Body padBottom={32}>
        <View style={{ gap: 24 }}>
          {status !== 'granted' && (
            <Surface>
              <View style={s.permission}>
                {status === 'denied' ? (
                  <>
                    <T w="medium">Notifications are off for AuCourant</T>
                    <T v="sec" tone="fg2">
                      Weekly reports and budget alerts will not arrive until you turn them on in Android settings.
                    </T>
                    <Button variant="secondary" onPress={() => NotifyNative.openSettings()}>
                      Open settings
                    </Button>
                  </>
                ) : (
                  <>
                    <T tone="fg2">AuCourant needs your permission to send weekly reports and budget alerts.</T>
                    <Button onPress={turnOn}>Turn on notifications</Button>
                  </>
                )}
              </View>
            </Surface>
          )}

          <View>
            <SectionLabel>Tell me about</SectionLabel>
            <Surface divided>
              <SwitchRow label="Weekly report" sub="Last week's money in and out." checked={weeklyOn} onChange={(v) => setNotify({ notifyWeekly: v })} />
              <SwitchRow label="Budget alerts" sub="When a budget reaches 80% and when it is used up." checked={notifyPrefs.notifyBudgets} onChange={(v) => setNotify({ notifyBudgets: v })} />
              <SwitchRow
                label="Payments that need a category"
                sub="A reminder when payments are not in a category yet."
                checked={notifyPrefs.notifyWaiting}
                onChange={(v) => setNotify({ notifyWaiting: v })}
              />
            </Surface>
          </View>

          <View>
            <SectionLabel>When the weekly report arrives</SectionLabel>
            <View
              style={[s.pickers, !weeklyOn && s.off]}
              pointerEvents={weeklyOn ? 'auto' : 'none'}
              accessibilityState={{ disabled: !weeklyOn }}
              importantForAccessibility={weeklyOn ? 'auto' : 'no-hide-descendants'}
            >
              <PickerField label="Day" value={DAYS[notifyPrefs.weeklyDay % 7]} onPress={() => setDayOpen(true)} />
              <TimeField label="Time" value={notifyPrefs.weeklyTime} onChange={(v) => setNotify({ weeklyTime: v })} />
            </View>
            {!weeklyOn && (
              <T v="sec" tone="fg2" style={{ marginTop: 8 }}>
                Turn on Weekly report to choose when it arrives.
              </T>
            )}
            <Surface style={{ marginTop: 16 }}>
              <Row title="Past reports" trailing={<CaretRightIcon size={20} color={c.fg2} />} onPress={() => push({ name: 'past-reports' })} />
            </Surface>
          </View>
        </View>
      </Body>
      <Sheet open={dayOpen} onClose={() => setDayOpen(false)} title="Day of the report">
        <View accessibilityRole="radiogroup" accessibilityLabel="Day of the report">
          {DAY_NAMES.map(({ day, name }) => (
            <RadioRow
              key={day}
              label={name}
              checked={notifyPrefs.weeklyDay === day}
              onSelect={() => {
                setNotify({ weeklyDay: day })
                setDayOpen(false)
              }}
            />
          ))}
        </View>
      </Sheet>
    </>
  )
}

const useStyles = makeStyles(() => ({
  permission: { padding: 16, gap: 12, alignItems: 'flex-start' },
  pickers: { gap: 16 },
  off: { opacity: 0.5 },
}))
