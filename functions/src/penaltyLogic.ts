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
