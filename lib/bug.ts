import { resource } from "ink";
import { callNative, onNativeMessage } from "ink/native";

export type BugSummary = { millis: number; fields: number; touches: number; swipes: number; keys: number; words: string[]; bytes: number };
/** The screen recording beside it (#139), if the screen was recorded too. */
export type BugVideo = { millis: number; bytes: number };
export type BugState = {
  recording: boolean;
  /** Milliseconds since it started, while it records. */
  elapsed: number;
  maxMillis: number;
  notificationsAllowed: boolean;
  /** The finished recording, if there is one. */
  summary?: BugSummary;
  video?: BugVideo;
};

const bug = (operation: string, payload: object = {}) => callNative("connected", operation, payload);

export const bugState = resource({
  key: () => ["bug"],
  load: async (): Promise<BugState> => JSON.parse(await bug("bugState")),
})();

// Back from the app where the bug happened, or from the share sheet: read the state again.
onNativeMessage("titankeys-state", () => void bugState.refresh());
onNativeMessage("titankeys-window", () => void bugState.refresh());

async function run(operation: string, payload: object = {}) {
  try {
    await bug(operation, payload);
  } finally {
    await bugState.refresh();
  }
}

/** With the screen (#139), Android asks for permission first, every time, and nothing starts on no. */
export const startBug = (screen = false) => run("bugStart", { screen });
export const stopBug = () => run("bugStop");
export const deleteBug = () => run("bugDelete");
/** Plays the screen recording inside TitanKeys (#139). */
export const watchBug = () => run("bugWatch");
