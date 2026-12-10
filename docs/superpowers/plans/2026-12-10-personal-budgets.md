# Personal Budgets, Weekly Report and Notifications Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Monthly budgets per category and overall, a Monday weekly report, and local notifications (budget 80%/100%, weekly report, payments waiting for a category) that work with the app closed, plus payment dates from the network's time.

**Architecture:** Pure maths twice, like the categoriser: `src/lib/budgets.ts` + `src/lib/weekly.ts` for the screens, and a new pure-Java `insights/` package for the notifications, with an agreement check between them. Android glue in `nativebridge/` (`Notifier`, `InsightsRunner`, `WeeklyAlarm`, `InsightsReceiver`, `NotifyModule`) reads Room, decides through `insights/`, and posts with `NotificationManagerCompat`. A sent log (`notice_sent`) makes every notice once-only.

**Tech Stack:** Expo SDK 58, React Native 0.88, TypeScript; Java (plain JDK for `sorting/` and `insights/`, AndroidX for the glue); Room; Node test scripts.

**Spec:** `docs/superpowers/specs/2026-12-10-personal-budgets-design.md`

## Global Constraints

- Personal only, real messages only (`dataSource === 'messages'`, use type Personal). Church, Organisation, sample data and developer flows post nothing and show no budget UI.
- Budgets are monthly, 1st to last day. A category budget counts the category's money out as `totalsOf` does (refunds reduce, fees excluded). The overall budget (`categoryId: null`) counts all money out **plus** fees.
- Carry-over off by default. When on: limit = amount + max(0, last month's limit − last month's spent), compounding from `carryFrom` month; overspending never shrinks a month.
- Alerts at 80% and 100%, once each per budget per month per amount; only when the crossing payment is dated within the last 48 hours of the phone's time.
- Weekly report: Monday to Sunday (as `periods.ts`), default Monday 08:00. Change = money difference and `Math.round(diff * 100 / last)` percent; last 0 and now not 0 → `'new'`; both 0 → no change line.
- Sent-log keys: `week:<Monday ISO>`, `budget:<budgetId>:<YYYY-MM>:<amount>:80` / `:100` (amount in the key is how an edited amount may alert again), `waiting`.
- First scan and the rescan after Erase all write due keys **without posting**.
- Lock screen: when a lock is set, `VISIBILITY_PRIVATE` with the public text from the spec's table.
- Channels: `reports` ("Reports"), `alerts` ("Budget alerts").
- Notification copy (exact; amounts via `money()` / its Java twin, e.g. `GHS 640.00`):
  - weekly: `Last week: <out> out (<±pct or new>), <in> in.` + ` <Category> is at <share>% of its budget.` when any budget is at 80%+ (the highest share); public `Your weekly report is ready`
  - 80%: `<Category>: <spent> of <limit> used this month`; 100%: `<Category> budget used up: <spent> of <limit>`; public `A budget needs a look`. The overall budget's name is `All spending`.
  - waiting: `<n> payments need a category` (`1 payment needs a category`); public `Some payments need a category`
- No `INTERNET` permission; no new npm packages (`PermissionsAndroid` asks `POST_NOTIFICATIONS`).
- New pure code (`src/lib/budgets.ts`, `src/lib/weekly.ts`, `insights/`) has no React Native or Android imports. No regex flags Android rejects.
- Commits: one conventional commit per file. Push to `origin master` only when the user asks.

## Review Focus

- A refund next month brings a budget back under 80% after the alert: no second 80% alert that month, and the screen shows the lower figure. Test in Task 2 and Task 3.
- Phone off over two Mondays: on boot only the latest week is sent. Test in Task 3.
- Clock set back after a report was sent: the same week is not sent again. Test in Task 3.
- A payment received at 23:58 on the 31st whose network time is 00:01 on the 1st: it belongs to the 1st (network time wins). Test in Task 1.
- Budget sheet with amount `0`, empty or `abc`: Save stays disabled. Test in Task 6 via `parseAmount` in `budgets.ts` (Task 2).

---

### Task 1: Payment date from the network's time, and the clock gap

**Files:**
- Modify: `native/android/java/com/aucourant/sorting/Model.java` (`Sms` gains `public long sent;`, read from JSON `"sent"`, and `public long when()` = `sent > 0 ? sent : date`)
- Modify: `native/android/java/com/aucourant/sorting/PersonalReader.java:95`, `ChurchSorter.java:82,227` (`Text.stamp(r.sms.when())`)
- Modify: `native/android/java/com/aucourant/nativebridge/SmsModule.java:91-112` (also select `Telephony.Sms.DATE_SENT`), `:74-77` (`putDouble("sent", ...)`)
- Modify: `native/android/java/com/aucourant/store/Scanner.java` (setting `clockGapMs` = `date − sent` of the newest SMS with `sent > 0`; unchanged when none)
- Modify: `src/screens/personal/home.tsx` (warning line when `|clockGapMs| > 86_400_000`)
- Test: `native/android/test/com/aucourant/sorting/SortCheck.java`

**Interfaces:**
- Produces: `Model.Sms.sent`, `Model.Sms.when()`; setting `clockGapMs: number` (ms, missing = unknown).

- [ ] **Step 1: Failing checks in `SortCheck`**: an SMS with `date` = 2026-12-31 23:58 and `sent` = 2027-01-01 00:01 reads as `2027-01-01`; with `sent = 0` reads as `2026-12-31`.
- [ ] **Step 2: Run** `npm run test:parser`. Expected: FAIL on the new checks.
- [ ] **Step 3: Implement** the Java changes above. `sms.date` keeps meaning `DATE` everywhere else (filters, look-back, `newestSms`).
- [ ] **Step 4: Home warning**: one line `Your phone's date looks wrong. Budgets and reports use it.` with button `Open date settings` (calls `NotifyModule.openDateSettings()` from Task 4; until then hide the button).
- [ ] **Step 5: Run** `npm run test:parser && npm run test:inbox && npx tsc --noEmit`. Expected: all pass.
- [ ] **Step 6: Commit** each file on its own (`feat(sorting): date payments by the network's time`, …).

### Task 2: Budget and weekly maths in TypeScript

**Files:**
- Create: `src/lib/budgets.ts`, `src/lib/weekly.ts`
- Modify: `src/lib/personal-data.ts` (type `Budget`)
- Create: `scripts/test-insights.js`; Modify: `package.json` (`"test:insights": "node scripts/test-insights.js"`)

**Interfaces:**
- Produces:
  - `type Budget = { id: string; categoryId: string | null; amount: number; carryOver: boolean; carryFrom: string | null }` (`carryFrom`: `YYYY-MM` when carry-over was turned on)
  - `monthOf(iso: string): string` (`YYYY-MM`); `monthRange(month: string): { from: string; to: string }`
  - `spentIn(b: Budget, txs: PTx[], refunds: Map<string, number>, month: string): number`
  - `limitIn(b: Budget, txs: PTx[], refunds: Map<string, number>, month: string): number`
  - `type BudgetState = { spent: number; limit: number; left: number; share: number; daysLeft: number }` (`share` = whole percent, `Math.floor(spent * 100 / limit)`; `daysLeft` counts today)
  - `budgetState(b, txs, refunds, today: string): BudgetState`
  - `suggestedAmount(categoryId: string | null, txs, refunds, today): number | null` (mean spent of the last 3 full months that have any payment, rounded up to GHS 10; null with none)
  - `parseAmount(text: string): number | null` (positive number with at most 2 decimals, commas allowed; else null)
  - `weekStart(iso: string): string` (Monday); `type Change = { diff: number; pct: number | 'new' | null }`; `change(now: number, before: number): Change`
  - `type WeeklyReport = { from: string; to: string; moneyIn: number; moneyOut: number; fees: number; inChange: Change; outChange: Change; feesChange: Change; top: { categoryId: string | null; out: number; change: Change }[]; budgets: { budget: Budget; state: BudgetState }[]; largest: PTx | null; waiting: number }`
  - `weeklyReport(txs: PTx[], budgets: Budget[], monday: string): WeeklyReport` (budget states as of Sunday; `waiting` = all payments with `categoryId === null`; `top` = 3 categories by money out this week, ties by name)
  - `reportWeeks(txs: PTx[], today: string): string[]` (Mondays, newest first, from the first payment's week to last week)

- [ ] **Step 1: Failing checks in `scripts/test-insights.js`** on hand-made payments (pattern: `scripts/test-personal-merge.js`):
  - Food budget 800, payments out 500 + 200 in December, fee 5 each → `spentIn` 700; overall budget → 710.
  - A 200 refund dated 2027-01-03 of a December payment → December spent 500.
  - Carry-over on from `2026-11`, amount 800, November spent 600 → December limit 1000; November spent 900 → December limit 800.
  - `change(120, 0)` → `{ diff: 120, pct: 'new' }`; `change(0, 0).pct` → `null`; `change(640, 520).pct` → `23`; `change(95, 100).pct` → `-5`.
  - `weekStart('2026-12-13')` (Sunday) → `'2026-12-07'`.
  - `suggestedAmount` with Sept 610, Oct 700, Nov 820 → `710`; with no payments → `null`.
  - `parseAmount('0')`, `''`, `'abc'`, `'-5'`, `'1.234'` → null; `'1,200.50'` → 1200.5.
  - `budgetState` on 2026-12-20, limit 800, spent 640 → `{ left: 160, share: 80, daysLeft: 12 }`.
- [ ] **Step 2: Run** `npm run test:insights`. Expected: FAIL (modules missing).
- [ ] **Step 3: Implement** both files, reusing `totalsOf` / `refundsByPayment` from `personal-merge.ts` and `addDays`, `weekdayOf` from `format.ts`.
- [ ] **Step 4: Run** `npm run test:insights && npx tsc --noEmit`. Expected: PASS.
- [ ] **Step 5: Commit** each file on its own.

### Task 3: `insights/` in Java, and the agreement check

**Files:**
- Create: `native/android/java/com/aucourant/insights/Budgets.java`, `Weekly.java`, `Notices.java`, `Notice.java`, `Money.java` (formats like `money()`)
- Create: `native/android/test/com/aucourant/insights/InsightsCheck.java`, `InsightsDump.java`
- Modify: `scripts/test-parser.js` (add `insights/` sources and suite `insights.InsightsCheck`), `scripts/test-insights.js` (agreement via `InsightsDump`, same compile-once pattern as `java-sorter.js`)

**Interfaces:**
- Consumes: `sorting.Model.PTx`, `Model.Category`.
- Produces:
  - `Budget` record in `Budgets` with the TS fields; `Budgets.spentIn`, `limitIn`, `state` with the TS semantics.
  - `Weekly.report(List<PTx>, List<Budget>, String monday)` with the TS field names (for the dump).
  - `final class Notice { String key; String channel; String text; String publicText; String target; }` (`target`: `week:<monday>`, `category:<id|all>`, `waiting`)
  - `final class Notices.Input { List<PTx> txs; List<Category> categories; List<Budget> budgets; Set<String> sent; String today; int minutesNow; boolean budgetsOn, waitingOn, weeklyOn; int weeklyDay /*1=Mon..7=Sun*/; int weeklyMinutes; }`
  - `static List<Notice> Notices.afterSave(Input in)`: due budget crossings and the waiting notice; also returns the key `!waiting` (a removal) when the count is 0 and `waiting` is in `sent`.
  - `static Notice Notices.weeklyDue(Input in)`: the report for the latest finished week if its send time has passed and its key is absent, else null.

- [ ] **Step 1: Failing `InsightsCheck`**:
  - Food 800: payments to 650 (dated today) → one notice `budget:<id>:2026-12:800:80`; to 820 → `…:100` only when 80 already sent; both due at once when jumping from 0 to 820.
  - Same crossing with the payment dated 3 days ago → no notice.
  - Key already in `sent` → no notice. Hidden category → no notice. `budgetsOn = false` → no notice.
  - Waiting: count 3, `waiting` absent → one notice `3 payments need a category`; present → none; count 0 with `waiting` present → removal `!waiting`.
  - Weekly: today Monday 2026-12-14 07:59 → null; 08:00 → `week:2026-12-07`; key present → null; today 2026-12-23 (phone off since the 13th) → only `week:2026-12-14`.
  - Text: weekly line equals `Last week: GHS 640.00 out (+23%), GHS 900.00 in. Food is at 80% of its budget.` for the matching fixture.
- [ ] **Step 2: Run** `npm run test:parser`. Expected: FAIL.
- [ ] **Step 3: Implement** the package. No Android imports, no regex flags.
- [ ] **Step 4: Agreement**: in `test-insights.js`, run the Task 2 fixtures plus the sample data (`seedPersonalTxs`) through `InsightsDump` (`spentIn`, `limitIn`, `report`) and compare with TS to 2 decimals.
- [ ] **Step 5: Run** `npm run test:parser && npm run test:insights`. Expected: PASS.
- [ ] **Step 6: Commit** each file on its own.

### Task 4: Posting notifications from Android

**Files:**
- Modify: `native/android/java/com/aucourant/store/Kinds.java` (`BUDGET = "budget"` in `WRITABLE`; `NOTICES = "notice_sent"`, not writable)
- Create: `native/android/java/com/aucourant/nativebridge/Notifier.java` (channels, post with public version, tap `PendingIntent` to the launch activity with extra `aucourantTarget`)
- Create: `native/android/java/com/aucourant/nativebridge/InsightsRunner.java`
- Create: `native/android/java/com/aucourant/nativebridge/NotifyModule.java`; Modify: `AuCourantPackage.java`
- Modify: `StoreModule.java` (`save`: after the transaction, if any table was `personal_tx`, `budget` or `category`, call `InsightsRunner.afterSave(ctx, false)`; `scan`: after `Scanner.scan`, `afterSave(ctx, first)`; `messageArrived`: same, `silent = false`)
- Create: `src/native/notify.ts` (typed bridge)

**Interfaces:**
- Consumes: `Notices.afterSave`, `Notices.weeklyDue`, `Notice`.
- Produces:
  - `InsightsRunner.afterSave(Context, boolean silent)` and `InsightsRunner.weekly(Context, boolean silent)`: build `Input` from Room (settings `useType`, `dataSource`, `notifyBudgets`, `notifyWaiting`, `notifyWeekly`, `weeklyDay`, `weeklyTime`), write returned keys to `notice_sent` in one transaction, then post each unless `silent`, the use type is not Personal, or permission is missing. Public version used when `dao().lock()` is not null.
  - JS `NotifyModule`: `status(): Promise<'granted' | 'denied' | 'ask'>`, `openSettings(): void` (app notification settings), `openDateSettings(): void`, `rearm(): void` (Task 5), `takeTarget(): Promise<string | null>` (the launch extra, cleared once read).

- [ ] **Step 1: Implement** `Kinds`, `Notifier`, `InsightsRunner`, `NotifyModule`, bridge, hooks. Settings defaults when missing: all three on, `weeklyDay` 1, `weeklyTime` `"08:00"`.
- [ ] **Step 2: Run** `npm run test:parser && npx tsc --noEmit` and the Gradle build (`JAVA_HOME="C:\Program Files\Android\Android Studio\jbr"`, `gradlew assembleDebug` with the long timeouts from AGENTS.md). Expected: success.
- [ ] **Step 3: Commit** each file on its own.

### Task 5: Weekly alarm, receivers and manifest

**Files:**
- Create: `native/android/java/com/aucourant/nativebridge/WeeklyAlarm.java` (`static void arm(Context)`: next `weeklyDay`/`weeklyTime` in local time via `AlarmManager.setAndAllowWhileIdle(RTC_WAKEUP, …)`; cancels when `notifyWeekly` is false)
- Create: `native/android/java/com/aucourant/nativebridge/InsightsReceiver.java` (own action `com.aucourant.WEEKLY`, `BOOT_COMPLETED`, `TIME_SET`, `TIMEZONE_CHANGED`, `MY_PACKAGE_REPLACED`: `goAsync`, `InsightsRunner.weekly(ctx, false)` on `StoreModule`'s worker, then `WeeklyAlarm.arm`)
- Modify: `StoreModule.load` (after load: `InsightsRunner.weekly(ctx, false)` and `WeeklyAlarm.arm`, so a missed report is sent on app open)
- Modify: `plugins/with-aucourant-native.js` (`withInsights`: `POST_NOTIFICATIONS`, `RECEIVE_BOOT_COMPLETED`, receiver `InsightsReceiver` `exported="false"` with the system actions)
- Test: `scripts/test-plugin.js`

- [ ] **Step 1: Failing `test-plugin.js` checks**: both permissions present; receiver declared with the four system actions; `INTERNET` still removed in EAS mode.
- [ ] **Step 2: Run** `npm run test:plugin`. Expected: FAIL.
- [ ] **Step 3: Implement** the plugin step and the two Java classes.
- [ ] **Step 4: Run** `npm run test:plugin` and the Gradle build. Expected: PASS.
- [ ] **Step 5: Commit** each file on its own.

### Task 6: Budgets in the store and screens

**Files:**
- Modify: `src/lib/personal.ts` (`budgets`, `setBudget(categoryId: string | null, amount: number, carryOver: boolean)`, `removeBudget(id)`; turning carry-over on sets `carryFrom = monthOf(today)`, off sets null; `mergeCategories` moves the budget when the target has none, else drops it)
- Modify: `src/lib/store.tsx` (`useSaved('budget', personal.budgets, true)`, `hydrate` line; settings `notifyWeekly`, `notifyBudgets`, `notifyWaiting`, `weeklyDay`, `weeklyTime`, `pNotifyCard: 'new' | 'dismissed' | 'done'`; after a settings save that changed `notifyWeekly`/`weeklyDay`/`weeklyTime`, call `rearm()`)
- Create: `src/screens/personal/budget.tsx` (`BudgetSheet`, `BudgetBar`)
- Modify: `src/screens/personal/categories.tsx` (bars, overall `All spending` row at top, `Set a budget` in `CategoryDetail`; merge sheet line `The budget on <from> will be dropped.` when both have one)
- Modify: `src/screens/personal/home.tsx` (up to 2 budgets with the highest `share`; the one-time card `Get a short report every Monday` / `Turn on` / `Not now`, shown once `dataSource === 'messages'` and `pNotifyCard === 'new'`)
- Test: `scripts/test-insights.js` (merge cases)

- [ ] **Step 1: Failing checks**: `mergeCategories` with budget only on the source → moves to target; on both → source budget dropped; `setBudget` twice for one category → one budget.
- [ ] **Step 2: Run** `npm run test:insights`. Expected: FAIL.
- [ ] **Step 3: Implement** the state, then the screens. Sheet: amount field (`parseAmount`; Save disabled while null), hint `About <money> a month lately` from `suggestedAmount`, switch `Carry unused money to next month`, `Remove budget`. Bar text `<spent> of <limit> · <left> left · <n> days to go`, over: `<money> over`; colours by share: under 80 normal, 80–99 warning token, 100+ error token. Saving the first budget while permission is `'ask'` asks `POST_NOTIFICATIONS` (via `PermissionsAndroid`) with the reason line first.
- [ ] **Step 4: Run** `npm run test:insights && npx tsc --noEmit`. Expected: PASS.
- [ ] **Step 5: Commit** each file on its own.

### Task 7: Weekly report screens, Settings > Notifications, taps

**Files:**
- Modify: `src/lib/store.tsx` (`Route` gains `{ name: 'weekly-report'; week: string }`, `{ name: 'past-reports' }`, `{ name: 'notifications' }`; on start and on resume, `takeTarget()` → `week:<monday>` opens `weekly-report`, `category:<id>` opens `category`, `category:all` opens the Categories tab, `waiting` opens the Categories waiting list; when locked, the route opens after unlock)
- Create: `src/screens/personal/weekly.tsx` (`WeeklyReportScreen` with prev/next, `PastReports`)
- Create: `src/screens/notifications.tsx` (switches, day and time picker, permission line `Notifications are off for AuCourant` + `Open settings`)
- Modify: `src/screens/settings.tsx` (row `Notifications`, Personal only), `src/screens/personal/home.tsx` (`Last week` card Monday to Wednesday), `src/AppShell.tsx` (routes)

- [ ] **Step 1: Implement** the screens from `weeklyReport` / `reportWeeks`. Change line format: `▲ GHS 120.00 (+23%)`, `▼ GHS 5.00 (−5%)`, `new`; no colour on spending rises. `Sort them` button on the waiting row goes to the Categories waiting list.
- [ ] **Step 2: Run** `npx tsc --noEmit` and all `npm run test:*`. Expected: PASS.
- [ ] **Step 3: Commit** each file on its own.

### Task 8: Docs and the phone checklist

**Files:**
- Modify: `docs/aucourant.prd.md` (lines 84 and 182: drop budgets from non-goals; add a short "Budgets, weekly report and notifications" section), `docs/architecture-personal.md` (lines 91, 143: replace; describe `insights/`, alarm, sent log, network time), `AGENTS.md` (layout `insights/`, `budgets.ts`, `weekly.ts`; rule "budget maths exists twice: change both, run `npm run test:insights`"; command `test:insights`), `docs/architecture.md` (Missing pieces: phone checks below)

- [ ] **Step 1: Write** the doc changes. Phone checks: budget alert with the app closed; lock-screen text with the lock on; Monday report after a restart; no repeat after changing the clock; refused permission line; first scan posts nothing; APK has `POST_NOTIFICATIONS` and no `INTERNET` (`aapt dump permissions`).
- [ ] **Step 2: Run** every `npm run test:*` and `npx tsc --noEmit`. Expected: all pass.
- [ ] **Step 3: Commit** each file on its own.
