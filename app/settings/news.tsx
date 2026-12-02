import { useEffect } from "react";
import { Screen, replace } from "ink";
import { newsText as text } from "../../lib/connected-text";

/**
 * The old News page: it folded into Settings > Notices, as "From TitanKeys" (#174). A link here, from a notification shown before
 * 3.0.4 or a feed entry, lands there.
 */
export default function News() {
  useEffect(() => replace("/settings/notices"), []);
  return <Screen title={text.title} />;
}
