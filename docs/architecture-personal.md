# Architecture: AuCourant Personal use

> High-level decision doc, version 3 (built on sample data, November 2026). Covers the **Personal** use type (also small businesses). The church and organisation design lives in `architecture.md` and still applies to everything shared. Intent lives in `aucourant.prd.md` (section 11). Figma is no longer used: this doc and the PRD describe the Personal screens.
> Same founder constraints: **Java**, **Android only**, **free resources only**, **everything on the phone**, **direct APK install**.

## Problem & goals

A person (or a small shop owner) gets a MoMo SMS for every payment they make or receive. The messages pile up, they are hard to search, and it is hard to answer simple questions: *Where did my money go this month? Who paid me today? How much did I pay in fees?*

AuCourant Personal reads the same SMS, sorts the money in and out, and shows it in a way that is easy to look through. Goals, in order:
1. **Easy to look through:** find any payment fast (by person, amount, word, date).
2. **Clear picture of a period:** totals only: money in, money out, fees paid, and spending by category. No balance.
3. **Almost no manual work:** most payments are put in a category automatically, and the user only decides the odd ones. **Success target: 0 payments left Uncategorised** when the user reviews a period.
4. **Same promises as before:** free, private, nothing leaves the phone.

Small business reading: money in is sales, the same people who pay again and again are customers, and "Today" is the end-of-day total. No separate mode is needed for this (see decisions).

## Approaches considered

**A. Same app, same data, a second set of views (recommended).**
The intake, parser, database, lock, export and themes are shared. Personal adds money direction, categories, people and period views on top. One APK, one codebase, one signing key.

**B. A separate personal app.**
Cleaner screens, but the parser, storage and lock are built twice and fixed twice. Two APKs to sign and share. Rejected: the founder asked for a choice inside one app.

**C. Connect to a bank or MoMo account service for clean data.**
Needs the internet, accounts and often fees, and breaks the "nothing leaves the phone" promise. Rejected.

**Why A:** the hard part (reading SMS into clean transactions) is already needed for churches. Personal is mostly new views and a categoriser on data the app already stores.

## Recommended approach

Shared with the church design (no change): SMS intake, parser registry, Room database, app lock and recovery code, themes, export (PDF, Excel and CSV), fonts and colours.

New for Personal, all on the phone:

1. **Wider parser:** more MTN message types are needed. Church use only needs "payment received". Personal needs sent money, payments to a merchant or bill, cash in, cash out, airtime and data, fees and reversals. One new parser class per type, same registry. Unknown messages still go to *Not read*, never dropped.
2. **Money direction:** every transaction is marked **in** or **out** from its type (received and cash in are in, the rest are out). Fees are stored on the transaction and also shown as their own total.
3. **Categoriser:** puts each payment in a category by simple rules (below). Explainable, no machine learning, works offline.
4. **People:** payments are summed per counterparty (the other side), by phone number. The user can give a person a nickname.
5. **Periods:** the church's *service* is replaced by a **period**: Today, This week, This month, Last month, or custom dates. No weekly service and no special sessions in Personal.
6. **Search:** fast search across name, number, amount, reference and the original message, using SQLite full-text search (free, built into Android).
7. **Personal views and navigation** (below).

### The categoriser

Rules are checked in this order and the first match wins:
1. **Number rule** (2026-12-01): money out whose whole reference is a number the user has put in a category (for example reference 1 is Food). The reference must be exactly that number, 1 to 6 digits: a rule for 1 does not match 10, 01 or 2024. Money in is never matched, because the person paying typed that reference. Personal Home suggests a number once it is the reference of 2 or more uncategorised payments out; the user picks a category or says *Not a category* (saved, never suggested again). Code: `src/lib/ref-suggest.ts`. Design: `docs/superpowers/specs/2026-12-01-personal-reference-numbers-design.md`.
2. **Person rule:** a counterparty number the user has put in a category (for example Kofi Boateng is Family).
3. **Word rule:** a word in the reference or merchant name the user has put in a category.
4. **Built-in type rule:** airtime and data purchases go to *Airtime and data*, bill payments to *Bills*, cash out to *Cash withdrawals*, fees to *Fees*.
5. Anything else is **Uncategorised**.

Default categories (the user can rename, add and hide): Food, Transport, Airtime and data, Bills, Family and friends, Savings, Business, Cash withdrawals, Fees, Other.

Learning is **suggest and confirm**, like merges. When the user puts a payment in a category, the app shows a message at the bottom: *Moved to Family. Also move 6 other payments to Kofi Boateng? Move them / Only this one*. A rule is only created if the user taps *Move them*, and future payments from that person then land in the category at once. Every change can be undone. The app never silently learns what a person means.

### Views (shape only)

Navigation is four tabs: **Home, Transactions, Categories, Export.** Settings is a gear on Home, same as church.

- **Home:** period selector, then *Money in*, *Money out* and *Fees paid*. Totals only, no balance. Then spending by category as simple bars (drawn by the app, no chart library). Then a *Needs attention* card: payments to categorise and messages not read.
- **Transactions:** the searchable list. Date headers with day totals, filters (In, Out, a category, a person), search box, a tap opens the detail with the original message. This is the "easier to look through" screen.
- **Transaction detail:** amount, person, category (tappable), fee, reference, and a collapsed *More details* with the balance after that payment and the original message. A link *See all with this person*.
- **Person view:** reached from a transaction. Total in, total out, count, nickname, and the list. For a shop this is the customer view.
- **Categories:** each category with its spending in the period, a tap shows its payments. Manage categories and rules here.
- **Export:** same screen as church, with the period instead of the service. PDF, Excel and CSV, choose fields, hide names option.

**Small business:** Home with the period set to *Today* is the daily total. *Money in* is sales. A person with many payments in is a repeat customer. There is no extra mode.

## Key decisions

**Stack:** unchanged from `architecture.md`, plus SQLite full-text search through Room (free, no dependency).

**Data model changes (shape only)**

- **Transaction** gets: direction (in or out), category (nullable), counterparty key, how the category was set (built-in rule, person rule, word rule, manual, undo). Existing fields (type, amount, fee, balance, raw SMS, parse status) already cover most of this.
- **Category:** name, whether built in, hidden or not, order.
- **CategoryRule:** kind (person or word), the number or word, category, created when the user taps *Move them*.
- **Counterparty:** normalized phone number, last seen name, nickname (optional).
- **Settings:** the use type (already there) decides which views show. Last selected period is remembered.
- **Group and references stay for church and organisation.** In Personal a reference is shown as a note on the payment and is searchable. It does not make groups. Since 2026-12-01 a reference that is only a number, on money out, can file payments through a number rule (see The categoriser). Both fields live on the same transaction, so switching the use type later loses nothing.

**Switching the use type later:** wording and screens change at once. Categories are worked out the first time Personal is opened (a quick local pass over the stored payments). Church groups and codes stay as they were.

**Boundaries & contracts**

- **No new permissions.** The contacts permission is **not** requested. Names come from the SMS and the user can type a nickname. This keeps "SMS only, no internet" as the trust message.
- **Privacy:** personal money is more private than a church's. Same rules: no network, no cloud, backups off, lock optional but suggested at setup, recovery code as before. Same lock as church: the user chooses a 4-digit PIN, 6-digit PIN or password, with optional fingerprint and a recovery code. Users set the lock up themselves, and setup can be done later. No database encryption in version 1 (founder decision, same as church).
- **No balance on Home.** Home shows totals only. The balance written in each SMS is still stored and appears only under *More details* on a payment, as the balance after that payment. The app never calculates a balance itself.
- **No fee warnings or line charts in version 1.** Budgets, the weekly report and notifications were added in December 2026: see "Budgets, weekly report and notifications" below.
- **Other networks:** many personal users are on Telecel or AirtelTigo. The person chooses MTN (senders `MobileMoney` and `MoMo`) or Telecel Cash (sender `T-CASH`), and only that network is read, so someone with both must switch to see the other's messages. Each network keeps its own saved data (`sorting/NetworkScope.java`). Telecel reads sent and received only. Telecel was read together with MTN until 2026-12-17 and dropped then: money sent from MTN to Telecel showed as money in, because the Telecel message is the other end of the same payment; keeping one network at a time avoids that. AirtelTigo is not read. Phone checks: `docs/architecture.md`, Missing pieces.
- **Parser is the one-way door again.** Directions and categories all depend on reading each type correctly. Wrong type means wrong direction and wrong totals, so the raw SMS stays next to every parsed field.

## Missing pieces

- **Real samples of every MTN message type** (sent, merchant and bill payment, cash out, airtime and data, reversal, failed). Only cash in, payment sent and payment received exist today. The founder's own inbox is the quickest source, with names and numbers hidden.
- ~~A PRD hypothesis for Personal~~: done, see `aucourant.prd.md` section 11.
- Telecel and AirtelTigo samples.

## Spikes & experiments

**Spike 1: How many message types does one real inbox have?**
```
Question:      Which MTN message types appear in a personal inbox, and how many parse today?
Spike:         Export the founder's own inbox (names and numbers hidden), count types, write the parser classes for the common ones, over 1 to 2 days
Decision rule: support every type that makes up most of the messages; send the rest to Not read and add them as samples arrive
```

**Spike 2: Do the category rules work?**
```
Question:      How much of a real month is categorised without the user doing anything?
Spike:         Run the rules over the same inbox and count Uncategorised, over half a day
Decision rule: keep suggest-and-confirm in every case; if most money out is Uncategorised, add smarter built-in word rules before building the learning flow
```

**Spike 3: Search speed on a cheap phone**
```
Question:      Is full-text search fast with 5,000 to 10,000 messages on a low-cost phone?
Spike:         Load a test database and time searches on 2 to 3 real phones, half a day
Decision rule: keep SQLite full-text search if results show in under half a second; otherwise search fewer fields
```

**Spike 4: Other networks**
```
Question:      Does the MTN template read Telecel and AirtelTigo messages at all?
Spike:         Try it on a few real messages from friends (names and numbers hidden), half a day
Decision rule: if most fail, add one parser class per network before promising Personal on them
```

## Decided in this round

- **First-run card says "Personal or business"** (Claude's pick, founder asked for a suggestion). One card, one use type for now. A separate Business card with its own words (sales, customers) can come later if shop owners need it.
- **Success target: 0 payments left Uncategorised** when the user reviews a period (founder). Note: this means 0 left over after the user's own review, not 0 without any user action. New people will always need one decision. The share categorised automatically is measured in the first month as a baseline, with no target yet.
- **Home shows totals only** (money in, money out, fees paid). No balance on Home.
- **Same lock as church:** PIN or password chosen by the user, optional fingerprint, recovery code, no database encryption in version 1.
- **Same app, same data, new views.** Personal is a use type, not a separate app.
- **Personal also serves small businesses** with no separate mode: the Today period is the daily total, money in is sales, repeat payers are customers.
- **Four tabs:** Home, Transactions, Categories, Export. Periods replace services. No weekly service or special sessions in Personal.
- **Easier to look through** means full-text search plus filters (in, out, category, person).
- **Categories by simple rules, learned only when the user confirms.** No machine learning.
- **No contacts permission.** Nicknames are typed by the user.
- **No fee warnings or line charts in version 1.** Fees and category totals are shown from day one. Budgets came later (December 2026).
- Church groups and codes are kept when switching use type.

## Open questions

- None. The PRD hypothesis is written (section 11).

## Built (November 2026)

The Personal views start on sample data and switch to the phone's real payments after the scan, at the same stage as the church screens (saved in Room, not yet run on a phone; see `architecture.md`, Missing pieces). New payments are read and categorised in Java (`sorting/PersonalReader.java`, `sorting/Categoriser.java`); edits on screen use `src/lib/categorise.ts`. Where things live:

| Piece | Where |
|---|---|
| Parser registries (MTN, Telecel), one class per type, reference cleaner | `native/android/java/com/aucourant/parser/` (plain Java, no Android imports) |
| Parser checks (plain JDK, no JUnit) | `native/android/test/.../ParserCheck.java`, run with `npm run test:parser` |
| Bridge | `SmsModule.parseMessages(bodies)` and `SmsNative.parse()` in `src/native/index.ts` |
| Parsed messages into payments (`toPersonalTxs`), checked by `npm run test:inbox` | `src/lib/inbox.ts` |
| Types, sample payments, default categories | `src/lib/personal-data.ts` |
| Categoriser (person rule, word rule, built-in type rule) | `src/lib/categorise.ts` |
| Periods | `src/lib/periods.ts` |
| State and actions (suggest and confirm, undo, nicknames) | `src/lib/personal.ts`, spread into the store |
| Screens | `src/screens/personal/` (home, transactions, person, categories, export) |

**Provisional parser templates.** Only *Payment received* and *Cash In* come from real samples. *Payment made* (sent), merchant payment, bill payment, cash out, airtime and data, and reversal are **best-guess wording**, marked `PROVISIONAL` in each class. The registry tries the specific wordings first (reversal, cash in and out, airtime, bills, merchants), then the plain payment ones. Every field (fee, tax, balance, reference, transaction ID) is read on its own, so a change in field order does not break a whole message. Unknown messages come back as `UNREAD` with the raw text. A developer-only *Parse my inbox* button (Settings, Developer) counts message types on a real phone without storing anything, which is the quickest way to run spike 1 and collect the real wording.

**Small choices made while building (two-way doors):**
- A reversal counts as money in (the money comes back). *Changed 2026-11-24:* a reversal is linked to the payment it undoes (`refundOf`), and neither counts; see Merges and refunds below.
- The user's own airtime and data top-ups are grouped as one "person", *Airtime and data*.
- Removing a rule does not move payments back. Only future payments are affected.
- Hiding a category takes it out of lists and pickers. Its payments keep the category.
- Category totals on the Categories tab are money out; a category with only money in shows its money in.
- Personal sample data starts with a few rules "confirmed earlier" (Ama Owusu is Family; *fresh mart* is Food; *fuel* is Transport; *goods* is Business) so the screens look like a real second month.

**Choices made while wiring real messages (two-way doors):**
- Real payments start with no rules: the sample rules are dropped at the first scan, so only the built-in type rules apply until the user confirms one.
- *Fees paid* is the MoMo fee plus any tax charged on the payment.
- A reversal message only quotes the reversed payment's ID. The person is taken from that payment; if it is not in the inbox the payment is shown as *Reversal*.
- A message that gives only a number (cash in) uses the name another message gave for that number.
- Names written in capitals in the SMS are shown in title case. Shop and biller names are kept as written.

The live receiver is shared with church (built 2026-11-23). Payments, categories, rules and nicknames are saved in Room since 2026-11-21.

## Merges and refunds (built 2026-11-24)

Design: `docs/superpowers/specs/2026-11-24-personal-merge-design.md`. Rules in `src/lib/personal-merge.ts`, checked by `npm run test:merge`.

- **People:** *Merge with another person* on a person's page moves the other person's payments, rules and nickname here; you choose which name to keep. The merge is saved (`person_merge`) and the Java scan follows it (`sorting/PersonMerges.java`), so new messages from the merged number land here too, even with the app closed. *Separate* on the same page undoes it at any time; rules stay with the kept person.
- **Categories:** *Merge into* in Manage categories moves a category's payments and rules into another and removes it. Built-in categories can receive a merge but cannot be merged away. Undo only from the message right after.
- **Refunds:** a payment's `refundOf` points at the payment it gives back. The scan sets it on a reversal; *This is a refund of…* sets it on any other money in. A refund never counts as money in; the payment it gives back counts only what was not returned, never below zero, even when the refund falls in a later period. Fees still count. Payments saved before this change are not linked: Erase all and scan again.

## Budgets, weekly report and notifications (built December 2026)

Design: `docs/superpowers/specs/2026-12-10-personal-budgets-design.md`. Built and checked with `npm run test:*`; not yet run on a phone (see `architecture.md`, Missing pieces). Personal only: Church and Organisation have no budgets. Sample data and the developer flows show budgets on screen, but save nothing and post nothing; only real messages are saved and notified.

**Budgets.** A saved list (kind `budget`): `{ id, categoryId | null, amount, carryOver, carryFrom }`. `categoryId: null` is the overall budget. Months run from the 1st to the last day. A category budget counts the category's money out as `totalsOf` does (refunds reduce it, fees are not part of it). The overall budget counts all money out plus fees. With carry-over on, a month's limit is the amount plus what was left last month (never below 0), compounding from the `carryFrom` month. Merging categories moves the budget to the target only if the target has none. Maths: `src/lib/budgets.ts`. Screens: `src/screens/personal/budget.tsx` (sheet and bar), the Categories screens and Home.

**Weekly report.** Monday to Sunday, as `periods.ts`. Change against the week before is the money difference and `Math.round(diff * 100 / last)` percent; last week 0 and this week not 0 reads *new*; both 0 shows no change line. Only the fact that a report was sent is stored; the screen recomputes from current data, so later category fixes show. Maths: `src/lib/weekly.ts`. Screens: `src/screens/personal/weekly.tsx` (one week, and Past reports), the Last week card on Home.

**Java twin.** The notices are decided in Java so they work with the app closed: `native/android/java/com/aucourant/insights/` (`Budgets`, `Weekly`, `Notices`, `Notice`, `Days`, `Cedis`) has no Android imports, like `parser/` and `sorting/`. The budget and weekly maths therefore exists twice. `npm run test:insights` runs the TypeScript checks and then runs the Java over the same inputs and the sample data, comparing to 2 decimals; `npm run test:parser` also runs `InsightsCheck`.

**Posting.** `nativebridge/InsightsRunner` reads Room and decides what is due; `Notifier` posts it with Android's own API on two channels, *Reports* and *Budget alerts* (budgets and waiting). Nothing new is installed from npm. With the app lock on, a notice is private on the lock screen with the short public text. A tap opens the app on its target (the week, the category, or the waiting payments), after the lock if there is one. `NotifyModule` and `src/native/notify.ts` are the bridge (permission status, settings screen, tap target). Notification permission (`POST_NOTIFICATIONS`, Android 13 and up) is asked from a one-time card on Home after the first real scan, and again when the first budget is set. If it is refused, budgets and reports still work on screen and Settings says what is off.

**When it runs.** After every save of payments, budgets or categories, from the screens' save queue and from the receiver with the app closed. The weekly check runs after the screens load, on the alarm, and on boot, time change, time zone change and app update.

**Alarm.** `WeeklyAlarm` sets one inexact alarm (`setAndAllowWhileIdle`, no exact-alarm permission) for the next report time, default Monday 8:00. `InsightsReceiver` handles it and the system broadcasts (`BOOT_COMPLETED`, `TIME_SET`, `TIMEZONE_CHANGED`, `MY_PACKAGE_REPLACED`), posts the report if it was not sent, and sets the next alarm. A report missed while the phone was off is sent at the next chance; if several were missed, only the latest. The store re-arms the alarm when the day or time changes. The config plugin declares the receiver and `RECEIVE_BOOT_COMPLETED`; `POST_NOTIFICATIONS` is in `app.json`. There is still no `INTERNET` in installed builds.

**Sent log (no repeats).** Kind `notice_sent`, written by Java only. Keys: `week:<Monday ISO>`, `budget:<id>:<YYYY-MM>:<amount>:80` and `:100`, and `waiting`. A notice posts only when its key is absent, and the key is written in the same transaction as the check, so clock changes, restarts and rescans do not repeat it. The amount is part of the key, so a budget whose amount is edited can alert again. Keys are written even when notification permission is missing, so allowing it later does not release a burst of old alerts. The `waiting` key is written when the count of payments with no category goes from 0 to more, and deleted when the count returns to 0, so the next uncategorised payment can notify again. Erase all clears the log; a rescan does not.

**No alerts about old history.** The first scan, and the rescan after Erase all, write the keys that are due without posting anything. After that, a budget alert is sent only when the payment that crosses the line is dated within the last 48 hours of the phone's time.

**Payment dates and the phone clock.** A payment's date is the network's sent time (`Telephony.Sms.DATE_SENT`) when it is above 0, otherwise Android's received time (`Model.Sms.when()`). This applies to Church and Organisation payments too. `sms.date` still means the received time, so the inbox filter, the receiver's look-back and the scanner's newest-message mark are unchanged. The scanner saves the setting `clockGapMs` (phone time minus network time, the smallest gap over the newest five messages that have a sent time, so one late delivery does not count) and `clockStamps` (those five messages' times, so a live scan of one message still compares five); Home warns when it is over 24 hours either way, with an *Open date settings* button. "Today" stays the phone's date. Payments saved before this keep their dates until Erase all and a rescan.

**Problem reports.** The notification code records only the error class in a report, never text from a payment.
