/**
 * Typed bridge to NotifyModule.java: notification status, system settings, and the target a
 * notification tap opened the app with. Posting happens in Java (InsightsRunner). Every call is a
 * no-op (or resolves a safe value) when the module is missing, as in Expo Go.
 *
 * Permission flow: status() is 'ask' on Android 13+ until the permission was requested once. The
 * screen that asks (PermissionsAndroid POST_NOTIFICATIONS) calls markAsked() right after, so a
 * later refusal reads 'denied' and the screen points to Android settings instead.
 */
import { NativeModules } from 'react-native'

export type NotifyStatus = 'granted' | 'denied' | 'ask'

type Native = {
  status(): Promise<NotifyStatus>
  markAsked(): void
  openSettings(): void
  openDateSettings(): void
  rearm(): void
  takeTarget(): Promise<string | null>
}

const native = () => NativeModules.AuCourantNotify as Native | undefined

export const NotifyNative = {
  available: () => !!native(),
  status: async (): Promise<NotifyStatus> => (await native()?.status()) ?? 'denied',
  markAsked: () => native()?.markAsked(),
  openSettings: () => native()?.openSettings(),
  openDateSettings: () => native()?.openDateSettings(),
  /** Sets the weekly alarm again from the saved settings (Task 5). */
  rearm: () => native()?.rearm(),
  /** What a notification tap opened: `week:<monday>`, `category:<id|all>`, `waiting`; once, then null. */
  takeTarget: async (): Promise<string | null> => (await native()?.takeTarget()) ?? null,
}
