import { useEffect } from "react";
import { Screen, replace, useSnapshot } from "ink";
import { state } from "../../lib/titankeys";
import { typingLanguages } from "../../lib/typing-settings";
import pageText from "../../tools/im/page-text.json";

/**
 * The old Typing page (#173): each language's fixes and punctuation now sit on its own page in Languages. A link to
 * /settings/typing, from an older notification or the guide, lands on the first language that's on, which has them.
 */
export default function Typing() {
  const result = useSnapshot(state);
  const language = result.status === "ready" ? typingLanguages(result.data).editing : undefined;
  useEffect(() => {
    if (language) replace({ path: "/settings/languages/language", params: { language: language.id } });
  }, [language?.id]);
  return <Screen title={pageText.typing.title} />;
}
