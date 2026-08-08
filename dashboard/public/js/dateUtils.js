// Mirrors functions/src/dateUtils.ts — keep in sync if that logic changes.
export function toDateString(date) {
  const formatter = new Intl.DateTimeFormat("en-CA", {
    timeZone: "Europe/Istanbul",
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
  });
  return formatter.format(date);
}

export function todayDateString() {
  return toDateString(new Date());
}

// Returns the last `count` date strings ending today, oldest first.
export function lastNDateStrings(count) {
  const out = [];
  for (let i = count - 1; i >= 0; i--) {
    const d = new Date();
    d.setDate(d.getDate() - i);
    out.push(toDateString(d));
  }
  return out;
}

export function formatDisplayDate(dateStr) {
  const [y, m, d] = dateStr.split("-");
  return `${d}.${m}.${y}`;
}
