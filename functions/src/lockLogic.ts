import type { Firestore } from "firebase-admin/firestore";
import type { CurrentState } from "./types";

export async function checkAndLockIfMissing(
  db: Firestore,
  dateStr: string
): Promise<void> {
  const logRef = db.doc(`dailyLogs/${dateStr}`);
  const stateRef = db.doc("state/current");
  await db.runTransaction(async (tx) => {
    const logDoc = await tx.get(logRef);
    if (logDoc.exists) {
      return;
    }
    const existing = await tx.get(stateRef);
    const streak = existing.exists ? (existing.data() as CurrentState).streak : 0;
    tx.set(
      stateRef,
      { locked: true, streak, lastUpdated: Date.now() },
      { merge: true }
    );
  });
}

export async function clearLockOnWeightLog(
  db: Firestore,
  dateStr: string
): Promise<void> {
  const stateRef = db.doc("state/current");
  await db.runTransaction(async (tx) => {
    const violationsSnap = await tx.get(
      db
        .collection("violations")
        .where("date", "==", dateStr)
        .where("dismissed", "==", false)
        .limit(1)
    );
    if (!violationsSnap.empty) {
      return; // an undismissed violation today takes precedence; leave locked
    }
    tx.set(stateRef, { locked: false, lastUpdated: Date.now() }, { merge: true });
  });
}
