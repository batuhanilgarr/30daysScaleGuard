# 30daysScaleGuard — Firebase Backend Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build the Firebase backend (Firestore schema + Cloud Functions) that tracks daily weight logs, activity, and Yemeksepeti violations, and drives the `locked` state that the watch reads.

**Architecture:** Firestore holds four collections (`dailyLogs`, `activity`, `violations`, `state`). Core business logic (lock/unlock decisions, penalty application) is written as plain, unit-testable TypeScript functions that take a Firestore `Firestore` instance as a parameter. Thin Cloud Functions v2 triggers (`onSchedule`, `onDocumentWritten`) call these functions. This keeps the logic testable against the Firestore emulator without needing to invoke the trigger framework itself.

**Tech Stack:** Firebase Cloud Functions (Node.js 20, TypeScript), Firestore, Firebase Emulator Suite, Jest, `firebase-admin`.

---

## File Structure

- `firebase.json` — Firebase project config (functions + firestore emulator)
- `.firebaserc` — project alias (user fills in real Firebase project ID)
- `firestore.rules` — security rules (dashboard reads via Auth, writes only from Cloud Functions/apps)
- `functions/package.json` — Cloud Functions dependencies
- `functions/tsconfig.json` — TypeScript config
- `functions/src/types.ts` — shared types: `DailyLog`, `ActivityEntry`, `ViolationEvent`, `CurrentState`
- `functions/src/dateUtils.ts` — `getTodayDateString()` pure helper
- `functions/src/lockLogic.ts` — `checkAndLockIfMissing()`, `clearLockOnWeightLog()`
- `functions/src/penaltyLogic.ts` — `applyYemeksepetiPenalty()`
- `functions/src/index.ts` — Cloud Functions triggers wiring the above logic
- `functions/src/__tests__/dateUtils.test.ts`
- `functions/src/__tests__/lockLogic.test.ts`
- `functions/src/__tests__/penaltyLogic.test.ts`

---

### Task 1: Project Scaffolding

**Files:**
- Create: `firebase.json`
- Create: `.firebaserc`
- Create: `firestore.rules`
- Create: `functions/package.json`
- Create: `functions/tsconfig.json`

- [ ] **Step 1: Create `firebase.json`**

```json
{
  "firestore": {
    "rules": "firestore.rules",
    "indexes": "firestore.indexes.json"
  },
  "functions": {
    "source": "functions",
    "predeploy": ["npm --prefix \"$RESOURCE_DIR\" run build"]
  },
  "emulators": {
    "functions": { "port": 5001 },
    "firestore": { "port": 8080 },
    "ui": { "enabled": true }
  }
}
```

- [ ] **Step 2: Create `firestore.indexes.json`**

```json
{
  "indexes": [],
  "fieldOverrides": []
}
```

- [ ] **Step 3: Create `.firebaserc`**

```json
{
  "projects": {
    "default": "REPLACE_WITH_YOUR_FIREBASE_PROJECT_ID"
  }
}
```

Not: `firebase projects:create` veya mevcut bir Firebase projesi ile `firebase use --add` çalıştırıp buradaki değeri gerçek proje ID'siyle değiştirmen gerekiyor. Bu adım Firebase Console'da manuel yapılır (kod planı bunu otomatikleştiremez).

- [ ] **Step 4: Create `firestore.rules`**

```
rules_version = '2';
service cloud.firestore {
  match /databases/{database}/documents {
    match /{document=**} {
      allow read: if request.auth != null;
      allow write: if false; // only Cloud Functions (Admin SDK) and trusted apps write
    }
  }
}
```

- [ ] **Step 5: Create `functions/package.json`**

```json
{
  "name": "functions",
  "engines": { "node": "20" },
  "main": "lib/index.js",
  "scripts": {
    "build": "tsc",
    "test": "jest",
    "test:emulator": "firebase emulators:exec --only firestore \"jest\""
  },
  "dependencies": {
    "firebase-admin": "^12.1.0",
    "firebase-functions": "^5.0.0"
  },
  "devDependencies": {
    "typescript": "^5.4.0",
    "jest": "^29.7.0",
    "ts-jest": "^29.1.0",
    "@types/jest": "^29.5.0",
    "@types/node": "^20.11.0"
  }
}
```

- [ ] **Step 6: Create `functions/tsconfig.json`**

```json
{
  "compilerOptions": {
    "module": "commonjs",
    "target": "es2020",
    "lib": ["es2020"],
    "outDir": "lib",
    "rootDir": "src",
    "strict": true,
    "esModuleInterop": true,
    "skipLibCheck": true
  },
  "include": ["src"]
}
```

- [ ] **Step 7: Install dependencies**

Run: `cd functions && npm install`
Expected: `node_modules/` created, no errors.

- [ ] **Step 8: Commit**

```bash
cd /Users/bhan/Desktop/30daysScaleGuard
git add firebase.json firestore.rules firestore.indexes.json .firebaserc functions/package.json functions/tsconfig.json functions/package-lock.json
git commit -m "chore: scaffold Firebase project structure"
```

---

### Task 2: Shared Types

**Files:**
- Create: `functions/src/types.ts`

- [ ] **Step 1: Create the types file**

```typescript
export interface DailyLog {
  weightKg: number;
  hungerBusterTaken: boolean;
  granolaLogged: boolean;
  loggedAt: number; // epoch millis
}

export interface ActivityEntry {
  steps: number;
  exerciseMinutes: number;
  calories: number;
  syncedAt: number; // epoch millis
}

export type ViolationType = "missed_weigh_in" | "yemeksepeti_order";

export interface ViolationEvent {
  date: string; // YYYY-MM-DD
  type: ViolationType;
  createdAt: number; // epoch millis
  dismissed: boolean; // user can dismiss false positives from the dashboard
}

export interface CurrentState {
  locked: boolean;
  streak: number;
  lastUpdated: number; // epoch millis
}
```

- [ ] **Step 2: Verify it compiles**

Run: `cd functions && npx tsc --noEmit`
Expected: no errors.

- [ ] **Step 3: Commit**

```bash
git add functions/src/types.ts
git commit -m "feat: add shared Firestore document types"
```

---

### Task 3: Date Utility (pure function, TDD)

**Files:**
- Create: `functions/src/dateUtils.ts`
- Test: `functions/src/__tests__/dateUtils.test.ts`

- [ ] **Step 1: Configure Jest — create `functions/jest.config.js`**

```javascript
module.exports = {
  preset: "ts-jest",
  testEnvironment: "node",
  testMatch: ["**/__tests__/**/*.test.ts"],
};
```

- [ ] **Step 2: Write the failing test**

```typescript
// functions/src/__tests__/dateUtils.test.ts
import { getTodayDateString } from "../dateUtils";

describe("getTodayDateString", () => {
  it("formats a date as YYYY-MM-DD in Europe/Istanbul time", () => {
    const date = new Date("2026-08-07T22:30:00.000Z"); // 01:30 Istanbul next day
    expect(getTodayDateString(date)).toBe("2026-08-08");
  });

  it("handles a date that is the same day in both UTC and Istanbul time", () => {
    const date = new Date("2026-08-07T10:00:00.000Z"); // 13:00 Istanbul same day
    expect(getTodayDateString(date)).toBe("2026-08-07");
  });
});
```

- [ ] **Step 3: Run the test to verify it fails**

Run: `cd functions && npx jest dateUtils`
Expected: FAIL with `Cannot find module '../dateUtils'`

- [ ] **Step 4: Write the implementation**

```typescript
// functions/src/dateUtils.ts
export function getTodayDateString(date: Date): string {
  const formatter = new Intl.DateTimeFormat("en-CA", {
    timeZone: "Europe/Istanbul",
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
  });
  return formatter.format(date); // en-CA locale formats as YYYY-MM-DD
}
```

- [ ] **Step 5: Run the test to verify it passes**

Run: `cd functions && npx jest dateUtils`
Expected: PASS (2 tests)

- [ ] **Step 6: Commit**

```bash
git add functions/jest.config.js functions/src/dateUtils.ts functions/src/__tests__/dateUtils.test.ts
git commit -m "feat: add Istanbul-timezone date formatting utility"
```

---

### Task 4: Lock Logic (Firestore emulator, TDD)

**Files:**
- Create: `functions/src/lockLogic.ts`
- Test: `functions/src/__tests__/lockLogic.test.ts`

- [ ] **Step 1: Write the failing tests**

```typescript
// functions/src/__tests__/lockLogic.test.ts
import * as admin from "firebase-admin";
import { checkAndLockIfMissing, clearLockOnWeightLog } from "../lockLogic";

admin.initializeApp({ projectId: "demo-30daysscaleguard" });
const db = admin.firestore();

beforeEach(async () => {
  const collections = ["dailyLogs", "state"];
  for (const name of collections) {
    const snap = await db.collection(name).get();
    await Promise.all(snap.docs.map((d) => d.ref.delete()));
  }
});

describe("checkAndLockIfMissing", () => {
  it("locks when there is no dailyLogs entry for the given date", async () => {
    await checkAndLockIfMissing(db, "2026-08-07");
    const state = (await db.doc("state/current").get()).data();
    expect(state?.locked).toBe(true);
  });

  it("does not lock when a dailyLogs entry already exists for the given date", async () => {
    await db.doc("dailyLogs/2026-08-07").set({
      weightKg: 88.5,
      hungerBusterTaken: true,
      granolaLogged: true,
      loggedAt: Date.now(),
    });
    await checkAndLockIfMissing(db, "2026-08-07");
    const stateDoc = await db.doc("state/current").get();
    expect(stateDoc.exists ? stateDoc.data()?.locked : false).toBe(false);
  });
});

describe("clearLockOnWeightLog", () => {
  it("sets locked to false and updates lastUpdated", async () => {
    await db.doc("state/current").set({ locked: true, streak: 3, lastUpdated: 0 });
    await clearLockOnWeightLog(db);
    const state = (await db.doc("state/current").get()).data();
    expect(state?.locked).toBe(false);
    expect(state?.lastUpdated).toBeGreaterThan(0);
  });
});
```

- [ ] **Step 2: Run the tests to verify they fail**

Run: `cd functions && firebase emulators:exec --only firestore "npx jest lockLogic"`
Expected: FAIL with `Cannot find module '../lockLogic'`

- [ ] **Step 3: Write the implementation**

```typescript
// functions/src/lockLogic.ts
import type { Firestore } from "firebase-admin/firestore";
import type { CurrentState } from "./types";

export async function checkAndLockIfMissing(
  db: Firestore,
  dateStr: string
): Promise<void> {
  const logDoc = await db.doc(`dailyLogs/${dateStr}`).get();
  if (logDoc.exists) {
    return;
  }
  const stateRef = db.doc("state/current");
  const existing = await stateRef.get();
  const streak = existing.exists ? (existing.data() as CurrentState).streak : 0;
  await stateRef.set(
    { locked: true, streak, lastUpdated: Date.now() },
    { merge: true }
  );
}

export async function clearLockOnWeightLog(db: Firestore): Promise<void> {
  const stateRef = db.doc("state/current");
  await stateRef.set({ locked: false, lastUpdated: Date.now() }, { merge: true });
}
```

- [ ] **Step 4: Run the tests to verify they pass**

Run: `cd functions && firebase emulators:exec --only firestore "npx jest lockLogic"`
Expected: PASS (3 tests)

- [ ] **Step 5: Commit**

```bash
git add functions/src/lockLogic.ts functions/src/__tests__/lockLogic.test.ts
git commit -m "feat: add lock/unlock logic for daily weigh-in"
```

---

### Task 5: Penalty Logic (Firestore emulator, TDD)

**Files:**
- Create: `functions/src/penaltyLogic.ts`
- Test: `functions/src/__tests__/penaltyLogic.test.ts`

- [ ] **Step 1: Write the failing tests**

```typescript
// functions/src/__tests__/penaltyLogic.test.ts
import * as admin from "firebase-admin";
import { applyYemeksepetiPenalty } from "../penaltyLogic";

const db = admin.firestore();

beforeEach(async () => {
  for (const name of ["violations", "state"]) {
    const snap = await db.collection(name).get();
    await Promise.all(snap.docs.map((d) => d.ref.delete()));
  }
});

describe("applyYemeksepetiPenalty", () => {
  it("resets streak to 0 and locks the watch", async () => {
    await db.doc("state/current").set({ locked: false, streak: 12, lastUpdated: 0 });

    await applyYemeksepetiPenalty(db, "2026-08-07");

    const state = (await db.doc("state/current").get()).data();
    expect(state?.streak).toBe(0);
    expect(state?.locked).toBe(true);
  });

  it("writes a violation record with type yemeksepeti_order", async () => {
    await applyYemeksepetiPenalty(db, "2026-08-07");

    const snap = await db
      .collection("violations")
      .where("date", "==", "2026-08-07")
      .where("type", "==", "yemeksepeti_order")
      .get();

    expect(snap.size).toBe(1);
    expect(snap.docs[0].data().dismissed).toBe(false);
  });
});
```

- [ ] **Step 2: Run the tests to verify they fail**

Run: `cd functions && firebase emulators:exec --only firestore "npx jest penaltyLogic"`
Expected: FAIL with `Cannot find module '../penaltyLogic'`

- [ ] **Step 3: Write the implementation**

```typescript
// functions/src/penaltyLogic.ts
import type { Firestore } from "firebase-admin/firestore";

export async function applyYemeksepetiPenalty(
  db: Firestore,
  dateStr: string
): Promise<void> {
  const violationRef = db.collection("violations").doc();
  await violationRef.set({
    date: dateStr,
    type: "yemeksepeti_order",
    createdAt: Date.now(),
    dismissed: false,
  });

  await db.doc("state/current").set(
    { locked: true, streak: 0, lastUpdated: Date.now() },
    { merge: true }
  );
}
```

- [ ] **Step 4: Run the tests to verify they pass**

Run: `cd functions && firebase emulators:exec --only firestore "npx jest penaltyLogic"`
Expected: PASS (2 tests)

- [ ] **Step 5: Commit**

```bash
git add functions/src/penaltyLogic.ts functions/src/__tests__/penaltyLogic.test.ts
git commit -m "feat: add Yemeksepeti violation penalty logic"
```

---

### Task 6: Wire Up Cloud Functions Triggers

**Files:**
- Create: `functions/src/index.ts`

- [ ] **Step 1: Write the triggers**

```typescript
// functions/src/index.ts
import * as admin from "firebase-admin";
import { onSchedule } from "firebase-functions/v2/scheduler";
import { onDocumentWritten, onDocumentCreated } from "firebase-functions/v2/firestore";
import { getTodayDateString } from "./dateUtils";
import { checkAndLockIfMissing, clearLockOnWeightLog } from "./lockLogic";
import { applyYemeksepetiPenalty } from "./penaltyLogic";

admin.initializeApp();
const db = admin.firestore();

// Runs every evening; locks the watch if today's weight hasn't been logged.
export const checkEveningDeadline = onSchedule(
  { schedule: "0 21 * * *", timeZone: "Europe/Istanbul" },
  async () => {
    const today = getTodayDateString(new Date());
    await checkAndLockIfMissing(db, today);
  }
);

// Fires when the watch/phone writes today's weight entry; clears the lock.
export const onWeightLogged = onDocumentWritten(
  "dailyLogs/{date}",
  async () => {
    await clearLockOnWeightLog(db);
  }
);

// Fires when the phone's NotificationListener writes a Yemeksepeti event.
export const onYemeksepetiEvent = onDocumentCreated(
  "rawEvents/{eventId}",
  async (event) => {
    const data = event.data?.data();
    if (!data || data.source !== "yemeksepeti") {
      return;
    }
    const dateStr = getTodayDateString(new Date());
    await applyYemeksepetiPenalty(db, dateStr);
  }
);
```

- [ ] **Step 2: Verify it compiles**

Run: `cd functions && npx tsc --noEmit`
Expected: no errors.

- [ ] **Step 3: Verify emulator boot**

Run: `cd /Users/bhan/Desktop/30daysScaleGuard && firebase emulators:start --only functions,firestore`
Expected: emulator UI starts, lists `checkEveningDeadline`, `onWeightLogged`, `onYemeksepetiEvent` with no errors. Stop with Ctrl+C.

- [ ] **Step 4: Commit**

```bash
git add functions/src/index.ts
git commit -m "feat: wire Firestore/scheduler triggers to lock and penalty logic"
```

---

## Notes for the Android app plan (next)

- The Android app's `NotificationListenerService` should write matched Yemeksepeti notifications to `rawEvents/{eventId}` with `{ source: "yemeksepeti", rawText: "...", detectedAt: <epoch> }` — this is what `onYemeksepetiEvent` listens for.
- The watch/phone bridge writes weight entries to `dailyLogs/{YYYY-MM-DD}` using the same date format as `getTodayDateString`.
- Both apps read `state/current.locked` to decide whether to show the lock screen.

## Self-Review

- **Spec coverage:** Firestore collections (`dailyLogs`, `activity`, `violations`/`state`) ✓ Task 2/4/5. Scheduled evening lock ✓ Task 6. Yemeksepeti penalty + streak reset ✓ Task 5/6. Weight-log unlock ✓ Task 4/6. `activity` collection type defined (Task 2) but no writer yet — that belongs to the Android app plan (phone writes directly via Admin/client SDK, no Cloud Function needed since it's a passive sync target). Dashboard reads directly from Firestore via Auth — covered by `firestore.rules` (Task 1), no separate task needed.
- **Placeholder scan:** none found.
- **Type consistency:** `CurrentState.locked/streak/lastUpdated` used consistently across `lockLogic.ts`, `penaltyLogic.ts`, and tests. `ViolationEvent.type` string literals (`"yemeksepeti_order"`) match between `types.ts` and `penaltyLogic.ts`.
