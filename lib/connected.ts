import { openURL, resource } from "ink";
import { callNative, onNativeMessage } from "ink/native";

/** What a touch on an announcement does: open a web page (url) or a page in the app (page). One of the two is empty. */
export type NewsAction = { label: string; url: string; page: string };
export type NewsEntry = { id: string; title: string; text: string; action: NewsAction | null; dismissed: boolean };

export type ConnectedState = {
  /** Announcements are on: the app checks the TitanKeys feed once a day. */
  announcements: boolean;
  notificationsAllowed: boolean;
  /** The entries for this version and build now, newest first. */
  entries: NewsEntry[];
  /** The user agreed to send swipe examples. */
  contribute: boolean;
  /** The guide ended and the user has not answered the offer yet. */
  offerDue: boolean;
  queued: number;
  queuedBytes: number;
  sent: number;
  sentAt: number;
  /** The random ID of this phone's examples, or "" when there is none. Shown so that deletion can be asked for later. */
  contributorId: string;
  /** A request to delete sent examples waits for a connection. */
  deletionPending: boolean;
  /** The contributions server is set in this build. Until it is, examples wait on the phone. */
  serverReady: boolean;
  privacyUrl: string;
};

const connected = (operation: string, payload: object = {}) => callNative("connected", operation, payload);

export const connectedState = resource({
  key: () => ["connected"],
  load: async (): Promise<ConnectedState> => JSON.parse(await connected("state")),
})();

// The app comes back to the front after the notification prompt or Android's settings; read the state again then.
onNativeMessage("titankeys-state", () => void connectedState.refresh());
onNativeMessage("titankeys-window", () => void connectedState.refresh());

async function run(operation: string, payload: object = {}) {
  try {
    await connected(operation, payload);
  } finally {
    await connectedState.refresh();
  }
}

export const setAnnouncements = (on: boolean) => run("announcements", { on });
export const allowNotifications = () => run("allowNotifications");
/** Opens a link; a Play Store page opens in the Play Store app, with its Update button (#206). */
export const openLink = (url: string) =>
  /^https:\/\/play\.google\.com\/store\/apps\/details\?/.test(url) ? connected("openStore", { url }) : openURL(url);
export const dismissEntry = (id: string) => run("dismissEntry", { id });
export const setContribute = (on: boolean) => run("contribute", { on });
export const declineContributions = () => run("declineContributions");
export const deleteQueued = () => run("deleteQueued");
export const deleteContributions = () => run("deleteContributions");
export const copyContributorId = () => connected("copyContributorId");

export const PRIVACY_URL = "https://everyones-niche.com/titankeys/privacy/";

export const kilobytes = (bytes: number) => bytes < 1024 * 1024 ? `${Math.ceil(bytes / 1024)} KB` : `${(bytes / 1_048_576).toFixed(1)} MB`;

/** What Sharing would send for today so far, and how many closed days wait to go (#96). */
export type SharedToday = {
  today: {
    day: string;
    counts: Record<string, number>;
    guide?: { furthest: string; finished: boolean; skipped: string[] };
    settings?: { set: string[] };
    app: string; build: string; android: string; phone: string;
  };
  waitingDays: number;
};

export const sharedToday = resource({
  key: () => ["shared"],
  load: async (): Promise<SharedToday> => {
    const answer = JSON.parse(await connected("shared")) as { today: string; waitingDays: number };
    return { today: JSON.parse(answer.today), waitingDays: answer.waitingDays };
  },
})();
