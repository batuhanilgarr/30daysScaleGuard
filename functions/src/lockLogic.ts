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
