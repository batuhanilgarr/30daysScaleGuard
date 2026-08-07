import * as admin from "firebase-admin";
import { applyYemeksepetiPenalty } from "../penaltyLogic";

admin.initializeApp({ projectId: "demo-30daysscaleguard" });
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

    await applyYemeksepetiPenalty(db, "2026-08-07", "event-1");

    const state = (await db.doc("state/current").get()).data();
    expect(state?.streak).toBe(0);
    expect(state?.locked).toBe(true);
  });

  it("writes a violation record with type yemeksepeti_order", async () => {
    await applyYemeksepetiPenalty(db, "2026-08-07", "event-1");

    const snap = await db
      .collection("violations")
      .where("date", "==", "2026-08-07")
      .where("type", "==", "yemeksepeti_order")
      .get();

    expect(snap.size).toBe(1);
    expect(snap.docs[0].data().dismissed).toBe(false);
  });

  it("is idempotent when called twice with the same eventId", async () => {
    await applyYemeksepetiPenalty(db, "2026-08-07", "event-1");
    await applyYemeksepetiPenalty(db, "2026-08-07", "event-1");

    const snap = await db
      .collection("violations")
      .where("date", "==", "2026-08-07")
      .where("type", "==", "yemeksepeti_order")
      .get();

    expect(snap.size).toBe(1);
  });
});
