import { PermissionsAndroid } from 'react-native'
import { NotifyNative } from '../native/notify'

/**
 * Asks for the notification permission when Android has not been asked yet. The caller shows the reason
 * first (the Home card, or the line before the first budget is saved). Resolves true when notifications
 * are allowed; false when they are blocked or refused (Settings then points to Android's settings).
 */
export async function askNotifications(): Promise<boolean> {
  const status = await NotifyNative.status()
  if (status === 'granted') return true
  if (status === 'denied') return false
  try {
    const result = await PermissionsAndroid.request('android.permission.POST_NOTIFICATIONS')
    return result === PermissionsAndroid.RESULTS.GRANTED
  } finally {
    // Whatever the answer, Android has been asked: a later refusal reads as 'denied'.
    NotifyNative.markAsked()
  }
}

/** What to show when the notification permission was refused or is blocked: the line and its Open settings action. */
export const NOTIFY_OFF_TEXT = 'Notifications are off. You can turn them on in Android settings.'
export const notifyOffAction = { label: 'Open settings', run: () => NotifyNative.openSettings() }
