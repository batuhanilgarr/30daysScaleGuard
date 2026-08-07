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
  async (event) => {
    if (!event.data?.after?.exists) {
      return;
    }
    await clearLockOnWeightLog(db, event.params.date);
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
    await applyYemeksepetiPenalty(db, dateStr, event.params.eventId);
  }
);
