/**
 * TitanTools, TitanKeys' sidekick app, in Settings (owner, 2026-12-02, #182 item 5): its card's words and where to get it.
 * The card (lib/titantools-card.tsx) opens TitanTools when it's installed, or this page when it isn't. F: draft words, taken
 * from the README's TitanTools section.
 */
export const TITANTOOLS_PAGE = "https://everyones-niche.com/titankeys/?ref=titankeys-app#tools"; // ref: the site counts the source (site/visit.js)

export const titanToolsText = {
  section: "TitanTools",
  title: "TitanTools",
  tagline: "TitanKeys' sidekick app",
  /** One line each: canvas text doesn't wrap. */
  features: ["Key light, hold-a-letter shortcuts,", "layout switch and more."],
  open: "Open TitanTools",
  get: "Get TitanTools",
};
