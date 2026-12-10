# Personal: budgets, weekly report and notifications

Date: 2026-12-10. Status: design, awaiting approval.

## Intent

AuCourant Personal already sorts MoMo money in and out into categories. This adds the next step: telling the user, without them opening the app, how their spending is going.

- **Budgets** per category (and one overall), by the month.
- **A weekly report** every Monday, with a notification.
- **Notifications** for budgets, the weekly report, and payments waiting for a category.
- **A sturdier date** for each payment, so a wrong phone clock does less harm.

The user did not say why they want it now; the decisions below are theirs where marked, the rest are the builder's calls and can be changed.

## Goals

1. A user can set a monthly budget on any category, and one overall budget for all money out, and see how much is used and left.
2. A notification when a budget reaches 80% and when it reaches 100%, the moment the payment arrives, app open or closed.
3. A weekly report for last Monday to Sunday, every Monday at 8:00, with a notification, comparing with the week before in money and percent.
4. One notification when payments start waiting for a category.
5. Works with no internet, like the rest of the app.

## Non-goals

- **Savings goals.** Discussed and dropped by the user. The Savings category stays an ordinary category and can have a budget.
- **Church and Organisation.** They will get their own counterpart later (their "week" is a service or meeting, not spending). A separate design.
- A notification for every payment (the MoMo SMS already does that), fee warnings, line charts, weekly budgets, cloud anything.

## Anti-goals (would make it a failure even if it works)

- Amounts on the lock screen when the app lock is on.
- The same alert or report arriving twice (clock changes, restarts, rescans).
- Alerts that come late because they wait for the app to be opened.
- The screen and the notification disagreeing about a number.
- Asking for notification permission at first launch with no reason given.

## Decided with the user

- Budgets are monthly (1st to last day). Unused budget **does not** carry over by default; each budget has a **"Carry unused money to next month"** switch, off unless turned on.
- Budget alerts at **80%** and **100%**, once each per budget per month.
- Weekly report: **Monday 8:00**, about the week just ended. Shows money in, money out, fees, each with the change from the week before **in money and in percent**; top three categories by money out (with the same comparison); each budget's state; the largest payment; how many payments have no category, with a button to sort them. Day and time can be changed and the report turned off in Settings.
- Past reports can be looked back at. Each report is sent once per week.
- Payments waiting for a category: **one** notification when they start waiting; not again until all are sorted (count back to 0); then the next new uncategorised payment can trigger it again.
- No other notifications for now.
- Build approach: **Java does the work** (approach 1 below).

## Approaches

1. **Java (chosen).** A new pure-Java `insights/` package (no Android imports, JDK-tested like `parser/` and `sorting/`) works out budget use and weekly figures from Room. Java posts the notifications with Android's own notification API. The SMS receiver path, which already sorts and saves with the app closed, checks budgets right after saving. The weekly report is an Android alarm. The screens compute the same figures in TypeScript; a test checks Java and TypeScript agree, as `test:inbox` does for the categoriser. Trade-off: the budget maths exists twice.
2. **Headless JS.** Wake the JavaScript in the background so the logic lives only in TypeScript. Rejected: uncertain under React Native's new architecture (RN 0.88), slow and battery-heavy per SMS, and another crash path with no screen to report it.
3. **Only when the app opens.** Rejected: budget alerts would be late and the Monday report would not arrive by itself, which defeats both.

## Design

### Budgets

- Saved as a new list, kind `budget` (`store/Kinds.java`, writable, `useSaved` line, `hydrate` line). One row per budget: `{ id, categoryId | null, amount, carryOver }`. `categoryId: null` is the overall budget. At most one budget per category and one overall.
- **What counts (builder's call, matches how category totals already show):** a category budget counts the category's money out for the month as `totalsOf` works it out, so refunds reduce it and a refund in a later month reduces the payment it belongs to. Fees are not part of a category's money out. The overall budget counts all money out **plus** fees, because fees are money that left.
- Dates: a payment belongs to the month of its date (see "Dates and the phone clock").
- **Carry over:** when on, this month's limit = amount + what was left last month (never negative: overspending does not shrink the next month). It compounds month to month while the switch stays on. Turning it on starts from the current month (nothing carried from before). Builder's call.
- Hidden or merged categories: merging moves the budget to the target only if the target has none; otherwise the source budget is dropped (the merge sheet says so). A hidden category's budget stays but sends no alerts. Builder's calls.
- **Screens:**
  - Category detail: "Set a budget" opens a sheet with the amount (suggested: average monthly money out over the last three full months, rounded to GHS 10, shown only if there is data), the carry-over switch, and Remove.
  - Categories list: a progress bar on each category with a budget: "GHS 640 of 800 · GHS 160 left · 12 days to go". The overall budget sits at the top of the list.
  - Home: up to two budgets closest to their limit (highest share used), only if any budget exists.
  - Colours: under 80% normal, 80–99% warning token, 100%+ error token. Over budget reads "GHS 50 over".

### Weekly report

- Week = Monday to Sunday, as `periods.ts` already defines.
- Figures for week W and week W−1: money in, money out, fees (`totalsOf`); top three categories by money out with their W−1 figures; each budget's state at the end of W (for the month W ends in); largest payment out; count of payments with no category (now, not in W).
- **Change:** money difference and percent, `(this − last) / last`, rounded to a whole percent. If last week was 0 and this week is not: "new". If both 0: no change line. Rises are not coloured red; only budgets use warning colours.
- **Stored:** only the fact that week W's report was sent (see "Sent log"). The report screen recomputes figures from current data, so later category fixes show up. Builder's call: a frozen snapshot was rejected because a report that disagrees with the Categories screen is worse than one that changes.
- **Screens:** a Weekly report screen for one week (prev / next arrows) reachable from a "Last week" card on Home (shown Monday to Wednesday) and from the notification. A "Past reports" list lists every week since the first payment.

### Payments waiting for a category

- "Waiting" = Personal payments with `categoryId` null (money in or out, as the Categories screen counts them).
- After every save of Personal payments, Java compares the count with the stored flag: 0 → more than 0 posts the notification and sets the flag; back to 0 clears it. Nothing else posts it.

### Notifications

| Kind | Trigger | Text (lock off) | Lock screen with app lock on | Tap opens |
|---|---|---|---|---|
| Weekly report | Alarm, Monday 8:00 | "Last week: GHS 640 out (+23%), GHS 900 in. Food is at 80% of its budget." (budget line only if one is at 80%+) | "Your weekly report is ready" | That week's report |
| Budget 80% | Save of a payment that crosses it | "Food: GHS 640 of GHS 800 used this month" | "A budget needs a look" | Category detail |
| Budget 100% | Same | "Food budget used up: GHS 820 of GHS 800" | Same | Category detail |
| Waiting | Count goes from 0 to more | "3 payments need a category" | "Some payments need a category" | Categories, waiting list |

- Posted from Java with `NotificationManagerCompat`; no new npm package. Two Android channels: **Reports** (weekly) and **Budget alerts** (budgets and waiting), so either can be muted in Android settings.
- Lock screen: when the app lock is on, `VISIBILITY_PRIVATE` with the public version above. When it is off, the full text.
- If the app is locked, tapping goes to the lock screen first, then to the target. The target is passed as an intent extra and read by the store's route state on start or resume.
- Only for use type Personal with real messages. Church, Organisation, sample data and the developer flows post nothing.
- **No alerts about old history:** a budget alert fires only when the payment that crosses the line is dated in the last 48 hours. The first scan, and the rescan after Erase all, write the keys they would have posted without posting them, and set the waiting flag silently, so a first scan never produces a burst of notifications.
- Notifications are posted whether the app is open or not (builder's call: one path is simpler than a second in-app banner for the same event).
- **Permission (Android 13+, `POST_NOTIFICATIONS`):** asked from a one-time card on Personal Home after the first real scan (new installs and upgrades alike): "Get a short report every Monday" with Turn on / Not now. Turn on asks Android. If the card was dismissed, it is asked again the first time the user sets a budget. Builder's call: the weekly report is the first reason a new user meets, and budgets may never be set. If refused: Settings shows "Notifications are off for AuCourant" with a button that opens Android's app notification settings. Budgets and reports still work on screen.
- **Settings > Notifications:** switches for Weekly report (with day and time), Budget alerts, Payments waiting for a category. Defaults: weekly report on, budget alerts on, waiting on. Saved in the `setting` kind so Java can read them.

### Sent log (no repeats)

- New kind `notice_sent`, written by Java only (not in `WRITABLE`). Keys:
  - `week:<Monday ISO>` for weekly reports,
  - `budget:<budgetId>:<YYYY-MM>:80` and `…:100`,
  - `waiting` (present = flag set).
- A notice is posted only if its key is absent, then the key is written in the same transaction as the check. This is what stops repeats from clock changes, restarts and rescans.
- Rescan or Erase all: Erase all clears the log; a rescan does not (so rescanning the inbox does not resend this month's alerts).
- Editing a budget's amount in a month: the 80/100 keys for that month are cleared, so the new limit can alert once.

### Where the checks run

- **One entry point in Java**, e.g. `Insights.afterPersonalSave(db, settings, now)`, called by `StoreModule` after any write to `personal_tx`, `budget` or `category`, whichever path wrote it (the screens' save queue or the receiver with the app closed). It checks budgets and the waiting count and posts what is due.
- **Weekly alarm:** `AlarmManager.setAndAllowWhileIdle` (inexact, no exact-alarm permission) for the next report time. On firing, a receiver reads Room, posts the report if `week:<last Monday>` is absent, and sets the next alarm. Re-armed on `BOOT_COMPLETED`, `TIME_SET`, `TIMEZONE_CHANGED`, `MY_PACKAGE_REPLACED` and when the setting changes.
- **Missed reports** (phone off at 8:00): sent at the next chance (boot or app open) if that week's key is absent. If more than one week was missed, only the latest is sent.
- Manifest additions (via the config plugin, checked by `test:plugin`): `POST_NOTIFICATIONS`, `RECEIVE_BOOT_COMPLETED`, the alarm/boot receiver. Still no `INTERNET`.

### Dates and the phone clock

- Today each payment's date is Android's received time (`Telephony.Sms.DATE`), which comes from the phone's clock. Change: also read `Telephony.Sms.DATE_SENT` (the network's time) into a new `Model.Sms.sent` field, and `Text.stamp` uses it when it is above 0; otherwise `DATE`. `sms.date` keeps meaning `DATE`, so `readInbox`'s filter, the receiver's look-back and the scanner's newest-message mark are unchanged (they compare phone time with phone time). This applies to Church and Organisation payments too, since they share the stamp.
- Payments already saved keep their dates; Erase all and rescan re-dates them.
- "Today" stays the phone's date: there is no other clock without internet.
- **Wrong-clock warning (builder's call):** if the newest MoMo SMS's `DATE_SENT` and `DATE` differ by more than 24 hours, Home shows one line: "Your phone's date looks wrong. Budgets and reports use it." with a button to Android's date settings.
- The lock's wait is already clock-proof (`SystemClock.elapsedRealtime`); unchanged.

## Testing

- `insights/` JDK checks (`InsightsCheck`): budget use with refunds and fees, carry-over, 80/100 crossing, waiting flag, sent-log keys, week bounds, percent change including "new", missed weeks.
- `npm run test:insights` for the TypeScript side, and an agreement check that runs the Java over the sample data and compares with TypeScript, like `test:inbox`.
- `test:plugin`: the new permissions and receivers, still no `INTERNET`.
- `test:parser`: `DATE_SENT` is preferred and `DATE` is the fallback.
- Phone checks (added to `docs/architecture.md`, Missing pieces): alert with the app closed, lock-screen text with the lock on, Monday report after a restart, no repeat after changing the clock.

## Docs to update

- `docs/aucourant.prd.md`: remove budgets from "Not in the MVP" and from Personal's non-goals; add this section.
- `docs/architecture-personal.md`: replace the "No budgets" lines; describe `insights/`, the alarm and the sent log.
- `AGENTS.md`: layout (`insights/`), rules (budget maths exists twice: change both and run the agreement check), commands.

## Left to the builder

- Exact screen layouts within the existing kit and tokens, and copy wording within the PRD's terms.
- How the TypeScript and Java budget code is split into functions, and the notification ids.
- Whether `afterPersonalSave` runs on the save thread or a separate one, as long as it never blocks the screens.
- The order of work, as long as the clock change ships with or before the alerts.
