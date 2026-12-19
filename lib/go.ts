/**
 * Links through the website's go/ table (owner, 2026-12-03): the app knows only a fixed code for each place a link sits, and
 * site/go/links.json says where each code leads now, so a link's target changes with the website, never with a build. The
 * site counts each code as the visit's source (site/visit.js), so we see which place people come from.
 */
export const GO_BASE = "https://everyones-niche.com/titankeys/go/";

/**
 * The address for [id] from app [version]: the go page reads the table and sends the visit on. The table can give one version
 * its own target ("wn-reddit@3.0.4"), else the code's own ("wn-reddit").
 */
export const goURL = (id: string, version: string) =>
  `${GO_BASE}?to=${encodeURIComponent(id)}&v=${encodeURIComponent(version)}`;

/** The rows at the end of What's new, under Full release notes. The owner's words (2026-12-03); 3.0.6 swaps Reddit and Facebook for the language test (owner, 2026-12-19). */
export const GO = {
  whatsNew: [
    { id: "wn-test", label: "Test new languages early, once they're ready" },
  ],
} as const;
