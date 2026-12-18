# Telecel Cash as a second network — design

Date: 2026-12-18. Status: approved by the founder 2026-12-18 (Telecel sent/received samples added after approval).

## Intent

AuCourant reads only MTN MoMo since 2026-12-17. On a phone with both SIMs, one MTN→Telecel transfer sends two texts: MTN "sent" and Telecel "You have received … from MTN MOBILE MONEY". Reading both counted the same GHS 1.00 as money out *and* money in.

The founder wants Telecel Cash users to be able to use the app too. Each person **picks one network** (MTN or Telecel). The app reads only that network's messages. Since it never reads both ends of a transfer, nothing is counted twice and no pairing logic is needed.

## Goals

- A person can choose MTN or Telecel, at setup and later in Settings.
- Only the chosen network's messages are read: the inbox scan, the live SMS receiver and the weekly report/budget alerts.
- **Each network keeps its own data** (founder's choice, option 1). Switching from MTN to Telecel shows only Telecel payments, groups, categories, rules, merges, budgets and nicknames. Switching back brings MTN back exactly as it was.
- Telecel "sent" and "You have received" are read, from real samples (below).

## Telecel samples (real, 2026-11-24 and 2026-12-18; names and numbers must be anonymised in tests)

The sender (chat name) is `T-CASH`. Each message is the first block. The lines after it are promo text that comes in the same SMS or a separate one, and must not end up in the reference.

- **Sent, Telecel → Telecel:** `0000012345678901 Confirmed. GHS20.00 sent to 233205550123 - KWAME MENSAH on 2026-12-17 at 09:15:00. Your Telecel Cash balance is GHS12.40. You were charged GHS0.00. Your E-levy charge is GHS0.00. Do more with Telecel Cash! Reference: 1.` then promo lines ("Sending money from Telecel Cash to Telecel Cash remains FREE …", "Sendi k3k3!").
- **Received, Telecel → Telecel:** `0000012345678901 Confirmed. You have received GHS20.00 from 0205550456 - AMA OWUSU on 2026-12-17 at 09:15:00. Your Telecel Cash balance is GHS31.20. Reference: 1.` then "Stay alert. Never share your PIN …".
- **Received, MTN → Telecel:** `… You have received GHS1.00 from MTN MOBILE MONEY with transaction reference: Transfer From: 233…-NAME  on 2026-12-17 at 01:12:08. Your Telecel Cash balance is GHS… .` then `Ref: 1.` (the restored TelecelReceivedParser's sample).

Parsing notes: the party is "number - NAME on <date>" (number 10 or 12 digits, spaces around the hyphen), or "Transfer From: number-NAME" for MTN origin. The reference label is `Reference:` or `Ref:` and stops at the first ". " or line end, so "1." gives "1". The fee ("You were charged GHS0.00") and the E-levy are read as the fee when the model has a fee field, otherwise ignored. The date and time in the text ("on 2026-12-17 at 09:15:00") are the payment time, as the MTN templates use them.

## Non-goals

- Reading both networks at once, or a combined view.
- Pairing an MTN "sent" with a Telecel "received".
- AirtelTigo.
- Telecel templates other than "sent" and "received" (cash out, airtime, bills, merchant). Without real samples they would be guesses. Those texts go to *Not read*, which is the existing safe rule.

## Anti-goals (a failure even if it "works")

- Any MTN row showing while Telecel is chosen, or the other way round, on any screen, total, budget, notification or export.
- Losing or changing saved MTN data on update or on switching.
- Switching network changes the PIN/lock, mode or other preferences.

## Constraints

- Room schema stays at version 1: no migration (rejected approach C).
- Real SMS samples carry third-party names/numbers. Anonymise them before committing (the repo is on GitHub).
- Android regex: no `UNICODE_CHARACTER_CLASS` (crash of 2026-11-24). `test-parser.js` already checks this.
- No internet permission (the withoutInternet plugin stays).

## Approaches considered

- **A. Network-scoped list names (chosen).** Telecel lists are stored under their own `kind` names, e.g. `telecel:personal_tx`. Existing MTN rows keep their current names and are MTN by definition, so nothing moves. Settings and the lock stay shared. Risk: a load or save that forgets the scope mixes data. Tests guard against that (below).
- **B. A database file per network.** Mixing is impossible, but the lock and settings live in the database, so they would have to move out or be duplicated. The receiver and the insights job would also have to pick the file. More moving parts for the same result.
- **C. A `network` column on every row.** Same effect as A, but needs a Room migration that rewrites the phone's data: risk with no gain.

The founder picked A (2026-12-18).

## Design

### The choice

- New shared setting `network`: `"mtn"` (default, also when missing, so current installs stay MTN) or `"telecel"`.
- **Onboarding:** a new step `network` after `use-type`, before `ref-numbers`/`permission`. Sketch:

  ```
  Which mobile money do you use?
  ( ) MTN MoMo
  ( ) Telecel Cash
  AuCourant reads one at a time. You can switch later in Settings.
  [Back]                     [Next]
  ```
- **Settings:** the existing "Networks supported: MTN" row becomes a **Network** row showing the current choice. Tapping it opens a sheet with the two options. Switching asks first: "Switch to Telecel Cash? Your MTN payments are kept and come back if you switch back." Then the app switches, loads the other network's lists and, the first time that network is used, scans the inbox for it (with the usual progress screen).

### Which lists are per network (Java side only)

The scoping happens in Java. TypeScript keeps sending plain table names (`personal_tx`…), and Java turns them into the stored `kind`:

- A helper, e.g. `Kinds.scoped(network, kind)`, returns `kind` for MTN and `"telecel:" + kind` for Telecel. Shared kinds always return `kind` unchanged.
- **Per network:** TXS, GROUPS, MERGES, SUGGESTIONS, UNREAD, CODES, SPECIALS, PTXS, CATEGORIES, RULES, NICKNAMES, SEEN, CHANGES, PERSON_MERGES, BUDGET, NOTICES.
- **Shared:** SETTINGS and the lock table.
- Per-network *settings* written by the scanner (`dataSource`, `newestSms`) are stored under scoped keys (`telecel:newestSms`) so each network has its own "already scanned" point. `clockGapMs`/`clockStamps` describe the phone clock and stay shared.
- Every call site that reads or writes those kinds goes through the helper: `StoreModule` (load, save, scan, dropFormerSenders), `Scanner`, `InsightsRunner`, the live receiver path. The current network is read from the `network` setting in the database, so background work (receiver, weekly report) follows the same choice as the screens.

### Reading messages

- `MomoSenders` becomes network-aware: MTN = `mobilemoney|momo` (unchanged), Telecel = `t-cash`. `matches(network, address)` is used by `SmsModule.readInbox`, `SmsReceiver` and `StoreModule.scan`.
- `ParserRegistry.telecel()`: `TelecelSentParser` (new) and `TelecelReceivedParser`, restored from git (removed in 90d3f7c) and extended to the Telecel→Telecel wording and the `Reference:` label, with their tests. `ParserRegistry.mtn()` is unchanged and keeps `MtnTelecelPushParser` (MTN→Telecel = sent).
- `ParserRegistry.forNetwork(network)` picks the registry. `SmsModule.parseMessages` takes the network too.
- The one-time Telecel cleanup of MTN lists (`dropFormerSenders`, setting `formerSendersDropped`) stays as it is. It only touches the unscoped MTN lists, which is still right.

### Switching (TypeScript)

- `StoreModule.setNetwork(network)` saves the setting and returns the same payload as `load()`, for the new network.
- Before calling it, the store flushes the save queue. Afterwards it resets the queue's "last saved" snapshots to the newly loaded lists, so the next diff doesn't delete the new network's rows or re-save the old ones.
- If the new network has never been scanned (no scoped `dataSource`), the first-scan flow runs for it.

### Erase all

Erases everything, both networks and the lock, as today (`clearAllTables`). The confirm text says so.

### Settings stored in TypeScript

UI preferences in the settings blob (e.g. `pRefDismissed`, mode, coach steps) stay shared. My call: they are preferences, not payment data.

## Tests

- **Java (`ParserCheck`):** the three Telecel samples above (anonymised) parse as SENT/RECEIVED with amount, ID, balance, name, number, date and reference "1", with no promo text in the reference. A Telecel text of another kind (e.g. cash out wording) is UNREAD. MTN results are unchanged.
- **Java (store):** save rows on MTN, switch to Telecel, and Telecel lists are empty. Save on Telecel, switch back, and the MTN rows are exactly as before. The `seen_sms` of one network doesn't skip messages for the other. Insights read only the current network.
- **Senders:** `matches("mtn", "T-CASH")` is false, `matches("telecel", "MobileMoney")` is false.
- **TS (`test:persist`):** after a network switch, the queue diff against the new snapshot produces no removals.
- All existing `npm run test:*` suites and a Gradle compile pass.

## Phone checks (after an EAS preview build)

1. A fresh install on MTN works as today.
2. Switch to Telecel: the Telecel inbox is scanned and the GHS 1.00 shows as money in on Telecel. No MTN payments show.
3. Switch back to MTN: the MTN data is unchanged, and the GHS 1.00 shows as sent.
4. A new Telecel text while Telecel is chosen is added live. A new MTN text is ignored.
5. The lock and PIN are unchanged across switches.

## Left to the builder

- Exact wording and layout of the network step and sheet, in the style of the existing onboarding steps.
- Whether the scoped-key helper lives in `Kinds` or its own class.
- Where in the store the flush-then-switch sequence sits.
- Updating AGENTS.md, docs/architecture.md and the in-code comments that say "only MTN is read".
