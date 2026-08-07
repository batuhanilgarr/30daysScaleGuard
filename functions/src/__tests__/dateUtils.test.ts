import { getTodayDateString } from "../dateUtils";

describe("getTodayDateString", () => {
  it("formats a date as YYYY-MM-DD in Europe/Istanbul time", () => {
    const date = new Date("2026-08-07T22:30:00.000Z"); // 01:30 Istanbul next day
    expect(getTodayDateString(date)).toBe("2026-08-08");
  });

  it("handles a date that is the same day in both UTC and Istanbul time", () => {
    const date = new Date("2026-08-07T10:00:00.000Z"); // 13:00 Istanbul same day
    expect(getTodayDateString(date)).toBe("2026-08-07");
  });
});
