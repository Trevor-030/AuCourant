import { useState } from 'react'
import { Pressable, View } from 'react-native'
import { useApp } from '../lib/store'
import type { Network } from '../lib/persist'
import { RADIUS, makeStyles, useTheme } from '../theme'
import { AppBar, Button, Radio, T } from '../ui/kit'
import { Body } from '../ui/layout'
import { Dialog, Sheet } from '../ui/overlays'

const OPTIONS: { id: Network; title: string }[] = [
  { id: 'mtn', title: 'MTN MoMo' },
  { id: 'telecel', title: 'Telecel Cash' },
]

export const networkLabel = (n: Network) => OPTIONS.find((o) => o.id === n)!.title

/** Single-select list on one bordered surface, like the use type list. */
export function NetworkList({ value, onChange, disabled }: { value: Network; onChange: (v: Network) => void; disabled?: boolean }) {
  const s = useStyles()
  const { c } = useTheme()
  return (
    <View accessibilityRole="radiogroup" accessibilityLabel="Mobile money network" style={s.list}>
      {OPTIONS.map(({ id, title }) => {
        const on = value === id
        return (
          <Pressable
            key={id}
            accessibilityRole="radio"
            accessibilityState={{ checked: on, disabled: !!disabled }}
            disabled={disabled}
            onPress={() => onChange(id)}
            style={({ pressed }) => [s.item, on ? s.itemOn : pressed && { backgroundColor: c.inset }]}
          >
            <T w="medium" style={{ flex: 1 }}>
              {title}
            </T>
            <Radio checked={on} />
          </Pressable>
        )
      })}
    </View>
  )
}

/** A1b2 Network. Sits between Use type and Reference numbers (or the message access step). */
export function NetworkStep({ onBack, onNext }: { onBack: () => void; onNext: () => void }) {
  const { network, chooseNetwork, notify } = useApp()
  return (
    <>
      <AppBar onBack={onBack} />
      <Body padX={24} padBottom={16}>
        <T v="hero" w="display" accessibilityRole="header">
          Which mobile money do you use?
        </T>
        <T tone="fg2" style={{ marginTop: 8 }}>
          AuCourant reads one at a time. You can switch later in Settings.
        </T>
        <View style={{ marginTop: 24 }}>
          <NetworkList value={network} onChange={(n) => chooseNetwork(n).catch(() => notify("Couldn't save your choice. Try again."))} />
        </View>
      </Body>
      <View style={{ paddingHorizontal: 16, paddingBottom: 16 }}>
        <Button full onPress={onNext}>
          Continue
        </Button>
      </View>
    </>
  )
}

/**
 * Settings > Network. Choosing the other network asks first, then switches. While it switches the
 * dialog stays up with the button busy, so nothing can be edited and lost.
 */
export function NetworkSheet({ open, onClose }: { open: boolean; onClose: () => void }) {
  const { network, switchNetwork, notify } = useApp()
  const [target, setTarget] = useState<Network | null>(null)
  const [busy, setBusy] = useState(false)
  const other = target ?? (network === 'mtn' ? 'telecel' : 'mtn')
  const from = network
  const confirm = () => {
    if (!target || busy) return
    setBusy(true)
    switchNetwork(target)
      .then(() => {
        setTarget(null)
        onClose()
        notify(`Now reading ${networkLabel(target)}.`)
      })
      .catch(() => {
        setTarget(null)
        notify("Couldn't switch. Try again.")
      })
      .finally(() => setBusy(false))
  }
  return (
    <>
      <Sheet open={open && !target} onClose={onClose} title="Network">
        <T v="sec" tone="fg2" style={{ marginBottom: 16 }}>
          AuCourant reads one at a time. Each keeps its own payments.
        </T>
        <NetworkList value={network} onChange={(v) => (v === network ? onClose() : setTarget(v))} />
      </Sheet>
      <Dialog
        open={!!target}
        onCancel={() => setTarget(null)}
        title={`Switch to ${networkLabel(other)}?`}
        body={`Your ${networkLabel(from).split(' ')[0]} payments are kept and come back if you switch back.`}
        confirmLabel="Switch"
        confirmVariant="primary"
        busy={busy}
        onConfirm={confirm}
      />
    </>
  )
}

const useStyles = makeStyles((c) => ({
  list: { gap: 4, borderRadius: RADIUS.lg, borderWidth: 1, borderColor: c.stroke, backgroundColor: c.surface, padding: 4 },
  item: {
    minHeight: 64,
    flexDirection: 'row',
    alignItems: 'center',
    gap: 12,
    borderRadius: RADIUS.sm,
    borderWidth: 1,
    borderColor: 'transparent',
    paddingHorizontal: 12,
    paddingVertical: 12,
  },
  itemOn: { borderColor: c.accent, backgroundColor: c.selected },
}))
