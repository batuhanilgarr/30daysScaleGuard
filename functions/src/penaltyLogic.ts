import type { Firestore } from "firebase-admin/firestore";

export async function applyYemeksepetiPenalty(
  db: Firestore,
  dateStr: string,
  eventId: string
): Promise<void> {
  const violationRef = db.collection("violations").doc(eventId);
  const stateRef = db.doc("state/current");
  await db.runTransaction(async (tx) => {
    const existing = await tx.get(violationRef);
    if (existing.exists) {
      return;
    }
    tx.set(violationRef, {
      date: dateStr,
      type: "yemeksepeti_order",
      createdAt: Date.now(),
      dismissed: false,
    });
    tx.set(stateRef, { locked: true, streak: 0, lastUpdated: Date.now() }, { merge: true });
  });
}
