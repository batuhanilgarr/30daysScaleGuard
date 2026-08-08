import {
  db,
  doc,
  collection,
  onSnapshot,
  query,
  orderBy,
  updateDoc,
  addDoc,
} from "./firebase.js";

export function watchDailyLogs(cb) {
  return onSnapshot(collection(db, "dailyLogs"), (snap) => {
    const byDate = {};
    snap.forEach((d) => (byDate[d.id] = d.data()));
    cb(byDate);
  });
}

export function watchActivity(cb) {
  return onSnapshot(collection(db, "activity"), (snap) => {
    const byDate = {};
    snap.forEach((d) => (byDate[d.id] = d.data()));
    cb(byDate);
  });
}

export function watchViolations(cb) {
  const q = query(collection(db, "violations"), orderBy("createdAt", "desc"));
  return onSnapshot(q, (snap) => {
    const items = [];
    snap.forEach((d) => items.push({ id: d.id, ...d.data() }));
    cb(items);
  });
}

export function watchLabResults(cb) {
  const q = query(collection(db, "labResults"), orderBy("createdAt", "desc"));
  return onSnapshot(q, (snap) => {
    const items = [];
    snap.forEach((d) => items.push({ id: d.id, ...d.data() }));
    cb(items);
  });
}

export function watchState(cb) {
  return onSnapshot(doc(db, "state", "current"), (snap) => {
    cb(snap.exists() ? snap.data() : null);
  });
}

export function dismissViolation(id) {
  return updateDoc(doc(db, "violations", id), { dismissed: true });
}

export function addLabResult({ trigliserid, hdl, uricAcid }) {
  return addDoc(collection(db, "labResults"), {
    trigliserid,
    hdl,
    uricAcid,
    createdAt: Date.now(),
  });
}
