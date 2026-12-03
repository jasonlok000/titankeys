import { useEffect } from "react";
import { Screen, useSnapshot } from "ink";
import { markNotesSeen, state } from "../../lib/titankeys";
import { WhatsNew } from "../../lib/whats-new";

/**
 * Settings > What's new, from Notices, a notice's button or Help and feedback > About. Leaving it counts as reading this
 * release's notes, so Notices' What's new row and the Updated notice go (owner, 2026-12-02, #178).
 */
export default function WhatsNewPage() {
  const result = useSnapshot(state);
  const unread = result.status === "ready" && result.data.whatsNew;
  useEffect(() => () => { if (unread) void markNotesSeen(); }, [unread]);
  if (result.status !== "ready") return <Screen title="What's new" />;
  return <WhatsNew version={result.data.version} from={result.data.notesFrom} fresh={result.data.addedSettings} />;
}
