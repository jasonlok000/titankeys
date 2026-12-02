/**
 * What ← and × mean in Settings (owner's decision, 2026-11-12):
 * - ← goes back up, to the page's parent in Settings. It never jumps to the front page.
 * - × leaves Settings for the front page. Only the top of Settings has it, and it has no ←.
 *
 * Ink's ← and Android's Back both take the page under this one, so the stack must hold each page's parents. Inside
 * Settings it does, as each page opens the next. A link from outside, such as a notification, the guide or the keyboard,
 * would open a page alone, so Ink puts its parents, from [parentOf], under it. app/settings/index.tsx hands it to Ink.
 */
const TOP = "/settings";

/**
 * The guide's end screen, under every page it opens, such as /end/guide-boring (owner, 2026-11-13: "When going back from the
 * boring guide triggered from the end screen it should go back to the end screen. Applies to everything else for end screen.").
 * Back from the page uncovers it, and it opens the guide's end again, as it was left. See app/end/index.tsx.
 */
export const END = "/end";

/**
 * Pages that sit under another page and not under Settings itself. Every other page in Settings has TOP as its parent. Since #173
 * (option A) the top of Settings is a short list of groups, and every page keeps its path, so old links still land: only these
 * parents changed.
 */
const parents: Record<string, string> = {
  // Swiping and touchpad.
  "/settings/tap-keys": "/settings/touchpad",
  // Keys.
  "/settings/exact-apps": "/settings/keys",
  "/settings/exact-apps-add": "/settings/exact-apps",
  "/settings/exact-hold": "/settings/exact-apps",
  "/settings/enter-key": "/settings/keys",
  "/settings/enter-apps": "/settings/enter-key",
  "/settings/enter-apps-add": "/settings/enter-apps",
  // The bar.
  "/settings/hidden-bar": "/settings/bar",
  "/settings/hidden-bar-add": "/settings/hidden-bar",
  "/settings/bar-text-size": "/settings/bar",
  // Look and feel.
  "/settings/haptics": "/settings/look",
  "/settings/haptics-lab": "/settings/look",
  "/settings/accent": "/settings/look",
  // Your words and privacy.
  "/settings/contribute": "/settings/data",
  "/settings/contribute-about": "/settings/contribute",
  "/settings/contribute-delete": "/settings/contribute",
  "/settings/share-policy": "/settings/contribute",
  "/settings/rawlog": "/settings/data",
  "/settings/rawlog-delete": "/settings/rawlog",
  // Help and feedback, with Record a bug and the report form in Send feedback.
  "/settings/setup": "/settings/help",
  "/settings/guide": "/settings/help",
  "/settings/guide-boring": "/settings/guide",
  "/settings/feedback": "/settings/help",
  "/settings/bug": "/settings/feedback",
  "/settings/report": "/settings/feedback",
  "/settings/about": "/settings/help",
  "/settings/whats-new": "/settings/about",
  "/settings/licences": "/settings/about",
  // News folded into Notices (#174).
  "/settings/news": "/settings/notices",
  // A language's fixes and punctuation are on its page now. These open with the language as a parameter, which a parent can't
  // carry, so a link from outside goes up to /settings/typing, which lands on the first language's page.
  "/settings/fixes": "/settings/typing",
  "/settings/earlier-words": "/settings/fixes",
  "/settings/hold": "/settings/typing",
  "/settings/sentence-spaces": "/settings/typing",
  "/settings/shorthand": "/settings/fixes",
  "/settings/typing": "/settings/languages",
  "/settings/languages/guide": "/settings/languages/language",
  // English's spelling and Chinese's characters open from their language's page (app/settings/languages/language.tsx).
  "/settings/spelling": "/settings/languages",
  "/settings/chinese": "/settings/languages",
};

/**
 * A page's parent in Settings, null for the top of Settings or for the front page, or undefined for a page outside them.
 * The front page is the top of its own tree, so a link to it, such as the guide's Go type something, opens it alone, with
 * no ← for the moment before the playground covers it.
 */
export function parentOf(path: string): string | null | undefined {
  if (path === TOP || path === "/" || path === END) return null;
  // A page the guide's end opened has /end under it, which brings the end back as Back uncovers it.
  if (path.startsWith(`${END}/`)) return END;
  if (!path.startsWith(`${TOP}/`)) return undefined;
  if (parents[path]) return parents[path];
  // A page in a folder, such as /settings/data/reset, sits under the folder's own page.
  const folder = path.slice(0, path.lastIndexOf("/"));
  return folder.length > TOP.length ? folder : TOP;
}
