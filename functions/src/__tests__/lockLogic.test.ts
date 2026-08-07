import * as admin from "firebase-admin";
import { checkAndLockIfMissing, clearLockOnWeightLog } from "../lockLogic";

admin.initializeApp({ projectId: "demo-30daysscaleguard" });
const db = admin.firestore();

beforeEach(async () => {
  const collections = ["dailyLogs", "state", "violations"];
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
    await clearLockOnWeightLog(db, "2026-08-07");
    const state = (await db.doc("state/current").get()).data();
    expect(state?.locked).toBe(false);
    expect(state?.lastUpdated).toBeGreaterThan(0);
  });

  it("does not clear the lock when there is an undismissed violation for that date", async () => {
    await db.doc("state/current").set({ locked: true, streak: 3, lastUpdated: 0 });
    await db.collection("violations").add({
      date: "2026-08-07",
      type: "yemeksepeti_order",
      dismissed: false,
      createdAt: Date.now(),
    });
    await clearLockOnWeightLog(db, "2026-08-07");
    const state = (await db.doc("state/current").get()).data();
    expect(state?.locked).toBe(true);
  });

  it("clears the lock when the only violation for that date is dismissed", async () => {
    await db.doc("state/current").set({ locked: true, streak: 3, lastUpdated: 0 });
    await db.collection("violations").add({
      date: "2026-08-07",
      type: "yemeksepeti_order",
      dismissed: true,
      createdAt: Date.now(),
    });
    await clearLockOnWeightLog(db, "2026-08-07");
    const state = (await db.doc("state/current").get()).data();
    expect(state?.locked).toBe(false);
  });
});
