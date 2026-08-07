export interface DailyLog {
  weightKg: number;
  hungerBusterTaken: boolean;
  granolaLogged: boolean;
  loggedAt: number; // epoch millis
}

export interface ActivityEntry {
  steps: number;
  exerciseMinutes: number;
  calories: number;
  syncedAt: number; // epoch millis
}

export type ViolationType = "missed_weigh_in" | "yemeksepeti_order";

export interface ViolationEvent {
  date: string; // YYYY-MM-DD
  type: ViolationType;
  createdAt: number; // epoch millis
  dismissed: boolean; // user can dismiss false positives from the dashboard
}

export interface CurrentState {
  locked: boolean;
  streak: number;
  lastUpdated: number; // epoch millis
}
