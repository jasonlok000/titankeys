/**
 * Links through the website's go/ table (owner, 2026-12-03): the app knows only a fixed code for each place a link sits, and
 * site/go/links.json says where each code leads now, so a link's target changes with the website, never with a build. The
 * site counts each code as the visit's source (site/visit.js), so we see which place people come from.
 */
export const GO_BASE = "https://everyones-niche.com/titankeys/go/";

/** The address for [id]: the go page reads the table and sends the visit on. */
export const goURL = (id: string) => `${GO_BASE}?to=${encodeURIComponent(id)}`;

/** The rows at the end of What's new, under Full release notes. F: draft words. */
export const GO = {
  whatsNew: [
    { id: "wn-reddit", label: "Tell us what's next on Reddit" },
    { id: "wn-facebook", label: "Join us on Facebook" },
  ],
} as const;
