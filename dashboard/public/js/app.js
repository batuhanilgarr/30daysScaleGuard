import {
  auth,
  onAuthStateChanged,
  signInWithEmailAndPassword,
  signOut,
} from "./firebase.js";
import {
  watchDailyLogs,
  watchActivity,
  watchViolations,
  watchLabResults,
  watchState,
  dismissViolation,
  addLabResult,
} from "./data.js";
import { renderWeightChart } from "./charts.js";
import { lastNDateStrings, todayDateString, formatDisplayDate } from "./dateUtils.js";

const DAYS = 30;

const LAB_REFERENCE = {
  trigliserid: { label: "Trigliserid", min: 0, max: 150, unit: "mg/dL" },
  hdl: { label: "HDL", min: 40, max: 80, unit: "mg/dL" },
  uricAcid: { label: "Ürik asit", min: 3.4, max: 7, unit: "mg/dL" },
};

const VIOLATION_LABELS = {
  missed_weigh_in: "Kilo girilmedi",
  yemeksepeti_order: "Yemeksepeti siparişi",
};

let unsubscribers = [];
let dailyLogs = {};
let activity = {};

// ---------- Auth ----------

const loginScreen = document.getElementById("login-screen");
const appRoot = document.getElementById("app");
const loginForm = document.getElementById("login-form");
const loginError = document.getElementById("login-error");
const logoutBtn = document.getElementById("logout-btn");

loginForm.addEventListener("submit", async (e) => {
  e.preventDefault();
  loginError.textContent = "";
  const email = document.getElementById("login-email").value;
  const password = document.getElementById("login-password").value;
  try {
    await signInWithEmailAndPassword(auth, email, password);
  } catch (err) {
    loginError.textContent = "Giriş başarısız. E-posta veya şifre hatalı.";
  }
});

logoutBtn.addEventListener("click", () => signOut(auth));

onAuthStateChanged(auth, (user) => {
  if (user) {
    loginScreen.classList.add("hidden");
    appRoot.classList.remove("hidden");
    startWatchers();
  } else {
    appRoot.classList.add("hidden");
    loginScreen.classList.remove("hidden");
    stopWatchers();
  }
});

function stopWatchers() {
  unsubscribers.forEach((fn) => fn());
  unsubscribers = [];
}

function startWatchers() {
  stopWatchers();
  unsubscribers.push(watchState(renderStatusBar));
  unsubscribers.push(
    watchDailyLogs((data) => {
      dailyLogs = data;
      renderWeightTrend();
      renderHungerBusterGrid();
      renderDietPlan();
    })
  );
  unsubscribers.push(
    watchActivity((data) => {
      activity = data;
      renderActivityTiles();
    })
  );
  unsubscribers.push(watchViolations(renderViolations));
  unsubscribers.push(watchLabResults(renderRiskPanel));
  loadDietPlan();
}

let dietPlan = null;

// ---------- Status bar ----------

function renderStatusBar(state) {
  const bar = document.getElementById("status-bar");
  const label = document.getElementById("status-label");
  const streakEl = document.getElementById("status-streak");
  const todayEl = document.getElementById("status-today-logged");
  const dayEl = document.getElementById("status-day");

  const locked = !!state?.locked;
  bar.dataset.state = locked ? "locked" : "unlocked";
  label.textContent = locked ? "KİLİT AÇIK — SAAT KİLİTLİ" : "KİLİT KAPALI — SİSTEM NORMAL";
  streakEl.textContent = state?.streak ?? "0";
  dayEl.textContent = `${programDay()} / ${DAYS}`;

  const todayLog = dailyLogs[todayDateString()];
  todayEl.textContent = todayLog ? "Girildi" : "Girilmedi";
}

// Day 1 = the earliest dailyLogs date on record, if any; otherwise day 1.
function programDay() {
  const dates = Object.keys(dailyLogs).sort();
  if (!dates.length) return 1;
  const start = new Date(dates[0]);
  const today = new Date(todayDateString());
  const diff = Math.round((today - start) / 86400000) + 1;
  return Math.min(Math.max(diff, 1), DAYS);
}

// ---------- Weight trend ----------

function renderWeightTrend() {
  const dates = lastNDateStrings(DAYS);
  const weights = dates.map((d) => dailyLogs[d]?.weightKg ?? null);
  renderWeightChart(document.getElementById("weight-chart"), dates, weights);
}

// ---------- Activity ----------

function renderActivityTiles() {
  const container = document.getElementById("activity-tiles");
  const today = activity[todayDateString()];
  if (!today) {
    container.innerHTML = '<div class="empty-state">Bugün için veri yok</div>';
    return;
  }
  const tiles = [
    `<div class="stat-tile">
      <span class="label"><span class="swatch" style="background: var(--series-1)"></span>Adım</span>
      <span class="value">${today.steps ?? 0}</span>
    </div>`,
    `<div class="stat-tile">
      <span class="label"><span class="swatch" style="background: var(--series-3)"></span>Egzersiz</span>
      <span class="value">${today.exerciseMinutes ?? 0}<span class="unit">dk</span></span>
    </div>`,
    `<div class="stat-tile">
      <span class="label"><span class="swatch" style="background: var(--series-2)"></span>Kalori</span>
      <span class="value">${today.calories ?? 0}<span class="unit">kcal</span></span>
    </div>`,
  ];
  if (today.avgHeartRate != null) {
    tiles.push(`
      <div class="stat-tile">
        <span class="label">Nabız</span>
        <span class="value">${today.avgHeartRate}<span class="unit">bpm</span></span>
      </div>`);
  }
  if (today.sleepMinutes != null) {
    const hours = Math.floor(today.sleepMinutes / 60);
    const mins = today.sleepMinutes % 60;
    tiles.push(`
      <div class="stat-tile">
        <span class="label">Uyku</span>
        <span class="value">${hours}<span class="unit">sa</span> ${mins}<span class="unit">dk</span></span>
      </div>`);
  }
  if (today.bloodPressureSystolic != null && today.bloodPressureDiastolic != null) {
    tiles.push(`
      <div class="stat-tile">
        <span class="label">Tansiyon</span>
        <span class="value">${Math.round(today.bloodPressureSystolic)}/${Math.round(today.bloodPressureDiastolic)}<span class="unit">mmHg</span></span>
      </div>`);
  }
  container.innerHTML = tiles.join("");
}

// ---------- Violations ----------

function renderViolations(items) {
  const container = document.getElementById("violations-container");
  if (!items.length) {
    container.innerHTML = '<div class="empty-state">Kayıt yok</div>';
    return;
  }
  const rows = items
    .slice(0, 20)
    .map((v) => {
      const badgeClass = v.dismissed ? "status-muted" : "status-critical";
      const badgeText = v.dismissed ? "İptal edildi" : "Aktif";
      const action = v.dismissed
        ? ""
        : `<button class="text-action" data-dismiss-id="${v.id}">İptal et</button>`;
      return `
        <tr>
          <td>${formatDisplayDate(v.date)}</td>
          <td>${VIOLATION_LABELS[v.type] ?? v.type}</td>
          <td><span class="badge ${badgeClass}">${badgeText}</span></td>
          <td>${action}</td>
        </tr>
      `;
    })
    .join("");

  container.innerHTML = `
    <table class="data-table">
      <thead>
        <tr><th>Tarih</th><th>Tip</th><th>Durum</th><th></th></tr>
      </thead>
      <tbody>${rows}</tbody>
    </table>
  `;

  container.querySelectorAll("[data-dismiss-id]").forEach((btn) => {
    btn.addEventListener("click", () => dismissViolation(btn.dataset.dismissId));
  });
}

// ---------- Risk panel ----------

function renderRiskPanel(results) {
  const container = document.getElementById("risk-panel");
  if (!results.length) {
    container.innerHTML = '<div class="empty-state">Tahlil kaydı yok</div>';
    return;
  }
  const latest = results[0];

  const items = Object.entries(LAB_REFERENCE)
    .map(([key, ref]) => {
      const value = latest[key];
      if (value == null) return "";
      const inRange = value >= ref.min && value <= ref.max;
      const status = inRange ? "status-good" : "status-critical";

      // scale: 0 .. 1.4x of the wider of (max, value)
      const scaleMax = Math.max(ref.max * 1.4, value * 1.1);
      const rangeStartPct = (ref.min / scaleMax) * 100;
      const rangeWidthPct = ((ref.max - ref.min) / scaleMax) * 100;
      const markerPct = Math.min(100, (value / scaleMax) * 100);

      return `
        <div class="risk-item">
          <div class="risk-item-head">
            <span class="name">${ref.label}</span>
            <span class="badge ${status}">
              <span class="reading">${value} ${ref.unit}</span>
            </span>
          </div>
          <div class="risk-bar-track">
            <div class="risk-bar-range" style="left:${rangeStartPct}%; width:${rangeWidthPct}%;"></div>
            <div class="risk-bar-marker" style="left:${markerPct}%; background: var(--${status === "status-good" ? "status-good" : "status-critical"});"></div>
          </div>
          <div class="risk-item-ref">Referans: ${ref.min}–${ref.max} ${ref.unit}</div>
        </div>
      `;
    })
    .join("");

  container.innerHTML = items || '<div class="empty-state">Tahlil kaydı yok</div>';
}

document.getElementById("lab-form").addEventListener("submit", async (e) => {
  e.preventDefault();
  const trigliserid = parseFloat(document.getElementById("lab-trigliserid").value);
  const hdl = parseFloat(document.getElementById("lab-hdl").value);
  const uricAcid = parseFloat(document.getElementById("lab-uric").value);
  if ([trigliserid, hdl, uricAcid].some((v) => Number.isNaN(v))) return;
  await addLabResult({ trigliserid, hdl, uricAcid });
  e.target.reset();
});

// ---------- Hunger Buster grid ----------

function renderHungerBusterGrid() {
  const container = document.getElementById("hunger-buster-grid");
  const dates = lastNDateStrings(DAYS);
  container.innerHTML = dates
    .map((d) => {
      const log = dailyLogs[d];
      const taken = log ? !!log.hungerBusterTaken : null;
      const dayNum = d.slice(8);
      if (log == null) {
        return `<div class="day-cell" data-taken="false" title="${formatDisplayDate(d)} — veri yok">${dayNum}</div>`;
      }
      return `<div class="day-cell" data-taken="${taken}" title="${formatDisplayDate(d)} — ${taken ? "alındı" : "alınmadı"}">${dayNum}</div>`;
    })
    .join("");
}

// ---------- Diet plan ----------

async function loadDietPlan() {
  try {
    const res = await fetch("data/diet-plan.json");
    dietPlan = await res.json();
  } catch {
    dietPlan = null;
  }
  renderDietPlan();
}

function renderDietPlan() {
  const todayCard = document.getElementById("diet-today-card");
  const historyContainer = document.getElementById("diet-history-container");
  const plan = dietPlan;
  if (!plan?.days?.length) {
    todayCard.innerHTML = '<div class="empty-state">Diyet planı henüz eklenmedi</div>';
    historyContainer.innerHTML = "";
    return;
  }

  const todayDay = programDay();
  const today = plan.days.find((d) => d.day === todayDay) ?? plan.days[0];
  const past = plan.days.filter((d) => d.day < todayDay);

  todayCard.innerHTML = `
    <div class="diet-today-head">
      <span class="diet-today-daynum">Gün ${today.day} / ${plan.days.length}</span>
      <span class="diet-today-focus">${today.focus ?? ""}</span>
    </div>
    ${today.why ? `<p class="diet-today-why">${today.why}</p>` : ""}
    <ul class="diet-meals">
      ${(today.meals ?? []).map((m) => `<li>${m}</li>`).join("")}
    </ul>
    ${
      plan.notes?.length
        ? `<details class="diet-notes-toggle">
            <summary>Genel kurallar</summary>
            <ul class="diet-notes">${plan.notes.map((n) => `<li>${n}</li>`).join("")}</ul>
          </details>`
        : ""
    }
  `;

  if (!past.length) {
    historyContainer.innerHTML = "";
    return;
  }
  historyContainer.innerHTML = `
    <details class="diet-history">
      <summary>Geçmiş günler (${past.length})</summary>
      ${past
        .slice()
        .reverse()
        .map(
          (d) => `
        <details class="diet-day">
          <summary>
            <span class="day-num">Gün ${d.day}</span>
            <span class="day-focus">${d.focus ?? ""}</span>
          </summary>
          <ul class="diet-meals">${(d.meals ?? []).map((m) => `<li>${m}</li>`).join("")}</ul>
        </details>
      `
        )
        .join("")}
    </details>
  `;
}
