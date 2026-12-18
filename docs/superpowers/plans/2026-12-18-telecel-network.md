# Telecel network Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Each person picks MTN or Telecel. Only that network's messages are read, and each network keeps its own saved data.

**Architecture:** A shared setting `network` (`"mtn"` default, or `"telecel"`). Java maps every per-network list and setting to a stored name: unchanged for MTN, `telecel:` + name for Telecel. A pure class `sorting/NetworkScope` holds that mapping. TypeScript keeps using plain table names. Switching flushes the save queue, calls `StoreModule.setNetwork`, and reloads the lists. Telecel gets its own parser registry (sent, received) and sender (`T-CASH`).

**Tech Stack:** Java (Room, plain-JDK checks), Expo/React Native TypeScript.

**Spec:** `docs/superpowers/specs/2026-12-18-telecel-network-design.md`

## Global Constraints

- Room schema stays at version 1, with no migration. Existing rows are MTN by definition.
- `parser/` and `sorting/` have no Android imports. Regex: no `UNICODE_CHARACTER_CLASS` (test:parser checks this). Write `\u` escapes in Java through Node, not the Edit tool (the cp1252 gotcha).
- Real SMS in tests and docs are anonymised (made-up names, numbers, IDs, balances).
- Telecel sender: address contains `t-cash` (lower-cased). MTN: contains `mobilemoney` or `momo`. Sender IDs live only in `parser/MomoSenders.java`.
- Per-network lists: church_tx, church_group, merge_record, suggestion, unread, code_entry, special, personal_tx, category, category_rule, nickname, seen_sms, group_change, person_merge, budget, notice_sent. Shared: setting, the lock table.
- Per-network settings: `dataSource`, `newestSms`, `serviceId`, `periodId`, `firstRunCodes` (these point at per-network data). Every other setting is shared. `formerSendersDropped` is shared and touches only the MTN lists.
- Telecel prefix: `telecel:`. Network values: `"mtn"`, `"telecel"`. A missing or unknown value means `"mtn"`.
- Erase all clears everything (`clearAllTables`), both networks.
- Commits: one conventional commit per changed file. Push only when the founder asks.

## Review Focus

1. **A switch while a save is queued:** edits made just before switching land in the old network, never the new one. Task 4 test `switch flushes before loading`.
2. **Switching to a never-scanned network:** the screen shows empty lists (not the old network's, not sample data), then the first scan runs. Task 4 test `unscanned network loads empty and marks saved`.
3. **A Telecel message arrives while MTN is chosen** (and the reverse): it's ignored by the receiver and the scan. Task 3 checks `MomoSenders.matches(network, …)` at every inbox call. Task 1 tests the sender split.
4. **Promo text after "Reference: 1."**, in the same SMS: the reference is `1`. Task 1 test `telecel sent reference stops at promo`.
5. **The weekly report and budget alerts after a switch:** they read only the chosen network's payments. Task 2 tests the mapping. Task 3 routes `InsightsRunner` through it.

---

### Task 1: Telecel templates and senders

**Files:**
- Modify: `native/android/java/com/aucourant/parser/MomoSenders.java`, `ParserRegistry.java`
- Create: `native/android/java/com/aucourant/parser/TelecelSentParser.java`
- Create: `native/android/java/com/aucourant/parser/TelecelReceivedParser.java` (restore from `git show 90d3f7c^:native/android/java/com/aucourant/parser/TelecelReceivedParser.java`, then extend)
- Test: `native/android/test/com/aucourant/parser/ParserCheck.java`

**Interfaces:**
- Produces: `MomoSenders.MTN = "mtn"`, `MomoSenders.TELECEL = "telecel"`; `MomoSenders.matches(String network, String address)`; `MomoSenders.network(Object setting) -> String` (`"telecel"` only for exactly `"telecel"`, else `"mtn"`); `ParserRegistry.telecel()`; `ParserRegistry.forNetwork(String network)`. Keep `formerlyRead(address)` (true for `t-cash`, used only by the MTN cleanup). Remove the one-argument `matches` so that every call site has to pass a network.

- [ ] **Step 1: Write failing checks** in `ParserCheck`. Replace `senders()` and `telecel()`, and add `telecelSent()`. Use anonymised bodies built from the spec's samples (promo lines included, joined with `(char) 10`):

```java
eq("mtn reads MobileMoney", true, MomoSenders.matches("mtn", "MobileMoney"));
eq("mtn reads MTNMOMO", true, MomoSenders.matches("mtn", "MTNMOMO"));
eq("mtn ignores T-CASH", false, MomoSenders.matches("mtn", "T-CASH"));
eq("telecel reads T-CASH", true, MomoSenders.matches("telecel", "T-CASH"));
eq("telecel ignores MobileMoney", false, MomoSenders.matches("telecel", "MobileMoney"));
eq("missing network is mtn", "mtn", MomoSenders.network(null));
eq("odd network is mtn", "mtn", MomoSenders.network("airtel"));
// telecelSent: "0000012345678901 Confirmed. GHS20.00 sent to 233205550123 - KWAME MENSAH on 2026-12-17 at 09:15:00. Your Telecel Cash balance is GHS12.40. You were charged GHS0.00. Your E-levy charge is GHS0.00. Do more with Telecel Cash! Reference: 1." + nl + "Sending money from Telecel Cash to Telecel Cash remains FREE on the Telecel Play App. ..." + nl + "Sendi k3k3!"
eq("telecel sent type", TxType.SENT, s.type);
eq("telecel sent amount", 20.0, s.amount);
eq("telecel sent txId", "0000012345678901", s.txId);
eq("telecel sent balance", 12.40, s.balance);
eq("telecel sent fee", 0.0, s.fee);
eq("telecel sent tax", 0.0, s.tax);
eq("telecel sent number", "233205550123", s.counterpartyNumber);
eq("telecel sent name", "KWAME MENSAH", s.counterpartyName);
eq("telecel sent reference stops at promo", "1", s.rawReference);
// telecel→telecel received: "... You have received GHS20.00 from 0205550456 - AMA OWUSU on 2026-12-17 at 09:15:00. Your Telecel Cash balance is GHS31.20. Reference: 1." + nl + "Stay alert. ..."
eq("telecel received type", TxType.RECEIVED, r.type);   // amount 20.0, number "0205550456", name "AMA OWUSU", balance 31.20, rawReference "1"
// MTN-origin received (the existing telecel() body): RECEIVED via ParserRegistry.telecel(), amount 1.0, number "233545550172", name "ESI ADDO"; still UNREAD via ParserRegistry.mtn()
eq("telecel cash out wording is not read", TxType.UNREAD, ParserRegistry.telecel().parse("0000012345678901 Confirmed. You have withdrawn GHS50.00 from agent ...").type);
eq("forNetwork telecel", ParserRegistry.telecel(), ParserRegistry.forNetwork("telecel"));
eq("forNetwork default", ParserRegistry.mtn(), ParserRegistry.forNetwork(null));
```

- [ ] **Step 2:** Run `npm run test:parser`. Expected: compile errors or FAILs for the new names.
- [ ] **Step 3: Implement.**
  - `TelecelSentParser` recognises `^\s*\d{8,}\s+Confirmed\.\s+GHS…\s+sent to\b`. The party is `(\+?\d{10,12})\s*-\s*(.+?)\s+on\s+\d{4}-\d{2}-\d{2}`. The fee is `You were charged <AMT>`, the tax `E-levy charge is <AMT>`, the balance `balance is <AMT>`.
  - Reference for both Telecel parsers: label `Reference:` or `Ref:`, then text up to the first `.` followed by whitespace, a line end or the end of the text. "1." gives `"1"`, and "Ref: Ref." gives `"Ref"`.
  - `TelecelReceivedParser`: keep the "Transfer From:" party, and also accept the "from <number> - NAME on <date>" party.
  - `ParserRegistry.telecel()` is the list [`TelecelSentParser`, `TelecelReceivedParser`]. Update the class comments that say only MTN is read.
- [ ] **Step 4:** Run `npm run test:parser`. Expected: all pass. The previous Android-flag regex check also passes.
- [ ] **Step 5:** Commit each file on its own (`feat(parser): …`, `test(parser): …`).

### Task 2: NetworkScope (pure mapping)

**Files:**
- Create: `native/android/java/com/aucourant/sorting/NetworkScope.java`
- Test: `native/android/test/com/aucourant/sorting/SortCheck.java` (new `networkScope()`)

**Interfaces:**
- Consumes: `MomoSenders.network(Object)` (Task 1).
- Produces, all static:
  - `String list(String network, String kind)`: the kind unchanged for MTN or for `setting`, else `"telecel:" + kind`.
  - `String setting(String network, String key)`: the key unchanged for MTN or for shared keys. For a per-network key on Telecel, `"telecel:" + key`.
  - `String visibleList(String network, String storedKind)`: the plain kind if this stored kind belongs to `network`, else null.
  - `String visibleSetting(String network, String storedKey)`: the plain key if this stored key is shared or belongs to `network`, else null. For MTN, an unprefixed per-network key is visible and a `telecel:` key is not. For Telecel, an unprefixed per-network key is **not** visible, a `telecel:` key is (prefix removed), and shared keys are visible.
  - `boolean perNetworkSetting(String key)`: true for the five per-network keys.
- Kind names come as strings ("church_tx" …), so this class needs no `store` import. `Kinds` stays where it is.

- [ ] **Step 1: Write failing checks:**

```java
eq("mtn list unchanged", "personal_tx", NetworkScope.list("mtn", "personal_tx"));
eq("telecel list prefixed", "telecel:personal_tx", NetworkScope.list("telecel", "personal_tx"));
eq("settings never scoped as a list", "setting", NetworkScope.list("telecel", "setting"));
eq("telecel newestSms scoped", "telecel:newestSms", NetworkScope.setting("telecel", "newestSms"));
eq("telecel themePref shared", "themePref", NetworkScope.setting("telecel", "themePref"));
eq("mtn sees mtn list", "budget", NetworkScope.visibleList("mtn", "budget"));
eq("mtn hides telecel list", null, NetworkScope.visibleList("mtn", "telecel:budget"));
eq("telecel hides mtn list", null, NetworkScope.visibleList("telecel", "budget"));
eq("telecel sees own list", "budget", NetworkScope.visibleList("telecel", "telecel:budget"));
eq("telecel hides mtn dataSource", null, NetworkScope.visibleSetting("telecel", "dataSource"));
eq("telecel sees own dataSource", "dataSource", NetworkScope.visibleSetting("telecel", "telecel:dataSource"));
eq("telecel sees shared useType", "useType", NetworkScope.visibleSetting("telecel", "useType"));
eq("mtn hides telecel serviceId", null, NetworkScope.visibleSetting("mtn", "telecel:serviceId"));
```

- [ ] **Step 2:** Run `npm run test:parser`. Expected: FAIL (class missing).
- [ ] **Step 3:** Implement `NetworkScope` with the signatures above.
- [ ] **Step 4:** Run `npm run test:parser`. Expected: all pass.
- [ ] **Step 5:** Commit each file.

### Task 3: Java wiring (store, scan, receiver, insights)

**Files:**
- Modify: `native/android/java/com/aucourant/nativebridge/StoreModule.java`, `SmsModule.java`, `SmsReceiver.java`, `InsightsRunner.java`
- Modify: `native/android/java/com/aucourant/store/Scanner.java`

**Interfaces:**
- Consumes: Task 1 and Task 2 APIs.
- Produces:
  - `static String StoreModule.network(StoreDao dao)`: reads the shared `network` setting through `MomoSenders.network`.
  - `@ReactMethod setNetwork(String network, Promise)`: saves the `network` setting, then resolves with the same JSON as `load()` for that network.
  - `SmsModule.readInbox(Context, long sinceMillis, String network)`.
  - `SmsModule.parseMessages(ReadableArray bodies, String network, Promise)`.
  - `Scanner.scan(db, rows, opts)` and `Scanner.resume(db)` read the network themselves, via `StoreModule.network`-equivalent logic in `Scanner`, so the receiver path and the screen path agree.

- [ ] **Step 1:** `load()`: build the payload with `NetworkScope.visibleList` and `visibleSetting` (rows mapping to null are skipped, `seen_sms` is still skipped). Move the body into a private `String snapshot()` that both `load` and `setNetwork` call.
- [ ] **Step 2:** `save()`: store each table under `NetworkScope.list(network, table)`, after the `Kinds.WRITABLE` check on the plain name. `saveSettings()`: store each key under `NetworkScope.setting(network, key)`. Never let a settings blob from TypeScript change `network` (it's set only by `setNetwork`).
- [ ] **Step 3:** `scan()` and `messageArrived()`: read the inbox with the network and parse with `ParserRegistry.forNetwork(network)`. In `Scanner`, replace every `Kinds.X` list access with `NetworkScope.list(network, Kinds.X)`, and the `dataSource`/`newestSms` writes and reads with `NetworkScope.setting`. Do the same for `FIRST_SCAN_CLEARS` and `CHURCH`.
- [ ] **Step 4:** `InsightsRunner.decide()`: lists through `NetworkScope.list`, and the `dataSource` read through `NetworkScope.setting`.
- [ ] **Step 5:** `SmsReceiver.momoBody()`: match with the current network. Read it with `StoreModule.network(AuCourantDatabase.get(app).dao())` on the background thread, so the check moves from `momoBody` into the thread before `waitForInbox`. `parseMessages` (the developer tool) uses the current network.
- [ ] **Step 6:** `dropFormerSenders()` stays MTN-only. It uses the plain kinds and the plain `dataSource` key. Comment that this is deliberate.
- [ ] **Step 7:** Run `npm run test:parser`, `npm run test:inbox`, `npm run test:insights` and `npx tsc --noEmit`. Then compile: copy `native/android/java/com/aucourant` into `android/app/src/main/java/com/` and run `cd android && ./gradlew.bat :app:compileDebugJavaWithJavac -Dorg.gradle.internal.http.socketTimeout=300000 -Dorg.gradle.internal.http.connectionTimeout=300000` (it can take 20+ minutes; run it in the background). Expected: BUILD SUCCESSFUL, and all suites pass.
- [ ] **Step 8:** Commit each file.

### Task 4: Switching in the store (TypeScript)

**Files:**
- Modify: `src/native/store.ts`, `src/native/sms.ts` (or wherever `parseMessages` is bridged), `src/lib/store.tsx`, `src/lib/persist.ts`
- Test: `scripts/test-persist.js`

**Interfaces:**
- Consumes: `setNetwork` (Task 3).
- Produces:
  - `StoreNative.setNetwork(network: Network): Promise<Snapshot>`.
  - `export type Network = 'mtn' | 'telecel'` in `src/lib/persist.ts`.
  - `export async function switchLists(queue: SaveQueue, load: () => Promise<Snapshot>, kinds: string[]): Promise<Snapshot>` in `persist.ts`. It flushes, calls `load`, then `markSaved(kind, snap.lists[kind] ?? [], { replace: true })` for every kind, and returns the snapshot. If the flush fails, it throws and does not call `load`.
  - In the store: `network: Network` state (from `settings.network`, default `'mtn'`) and `switchNetwork(n: Network): Promise<void>`.

- [ ] **Step 1: Failing tests** in `test-persist.js`:
  - `switch flushes before loading`: a fake `send` records calls, and `load` asserts that the recorded sends already include the queued change.
  - `unscanned network loads empty and marks saved`: after `switchLists` with an empty snapshot, `sync('personal_tx', [])` queues nothing.
  - `failed flush keeps network`: `send` throws, `switchLists` rejects, and `load` is never called.
- [ ] **Step 2:** Run `npm run test:persist`. Expected: FAIL.
- [ ] **Step 3:** Implement `switchLists`. In `store.tsx`, split `hydrate` into the list part (`hydrateLists(snap)`, used by both) and the phase part. `switchNetwork(n)`:
  1. Call `switchLists(queue, () => StoreNative.setNetwork(n), ALL_KINDS)`.
  2. Run `hydrateLists`. When the snapshot's `dataSource` isn't `'messages'`, set every list to empty and `newestSms.current = 0`, and keep `dataSource` `'messages'` if message access is on, so the first scan saves. Otherwise use sample mode, as on a first run without access.
  3. `setNetwork(n)`.
  4. If the network was never scanned and access is on, push the `rescan` route, which scans from 0.

  `ALL_KINDS` is the 14 `useSaved` table names.
- [ ] **Step 4:** Run `npm run test:persist` and `npx tsc --noEmit`. Expected: pass.
- [ ] **Step 5:** Commit each file.

### Task 5: Screens: setup step and Settings row

**Files:**
- Create: `src/screens/network.tsx` (`NetworkStep`, `NetworkSheet`)
- Modify: `src/screens/onboarding.tsx`, `src/lib/store.tsx` (`OnbStep` gets `'network'`), `src/screens/settings.tsx`

**Interfaces:**
- Consumes: `network` and `switchNetwork` (Task 4).

- [ ] **Step 1:** `NetworkStep`, in the style of `UseTypeStep`. Copy, exactly:
  - Title: "Which mobile money do you use?"
  - Options: "MTN MoMo" and "Telecel Cash".
  - Note: "AuCourant reads one at a time. You can switch later in Settings."

  Flow: `use-type` → `network` → (`ref-numbers` | `permission`). Back from `ref-numbers`/`permission` goes to `network`. During setup, picking an option calls `StoreNative.setNetwork` (nothing is saved yet, so no flush is needed) and sets `network`.
- [ ] **Step 2:** In Settings, replace the "Networks supported" row with a **Network** row. `end` is "MTN MoMo" or "Telecel Cash", and tapping it opens `NetworkSheet`. Choosing the other network shows a confirm dialog: "Switch to Telecel Cash?" / "Your MTN payments are kept and come back if you switch back." (swap the names for the other direction), with buttons "Switch" and "Cancel". Then it calls `switchNetwork`. If that fails, show the snackbar "Couldn't switch. Try again." and stay on the current network.
- [ ] **Step 3:** In the Erase all confirm, the text says that both networks' payments are erased (keep the existing wording style, and add "MTN and Telecel").
- [ ] **Step 4:** Run `npx tsc --noEmit`. Check the screens in a dev build if one is available. Otherwise this is a phone check after the EAS build.
- [ ] **Step 5:** Commit each file.

### Task 6: Docs and full check

**Files:**
- Modify: `AGENTS.md` (rule on MoMo senders, state of the app), `docs/architecture.md`, `docs/architecture-personal.md` (the "only MTN is read" lines), and the Missing pieces phone checks from the spec.

- [ ] **Step 1:** Update the docs to say: one network at a time, data kept per network, Telecel sent/received only, sender `T-CASH`, `NetworkScope` as the single mapping.
- [ ] **Step 2:** Run every `npm run test:*`, `npx tsc --noEmit` and `npx expo-doctor`. Expected: all pass (the known test:parser speed-check flake aside: note it if it shows).
- [ ] **Step 3:** Commit each file. Push only if the founder asks.
