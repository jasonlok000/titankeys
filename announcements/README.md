# Announcements

The news that TitanKeys shows (#42): a new version, the move to Google Play, or other important news. The app downloads
`site/feed.json` from `https://everyones-niche.com/titankeys/feed.json` once a day, and when the app opens (at most every
10 minutes, #137), checks its Ed25519 signature, and shows each new entry once as a silent notification, only while no text
field is active. Settings > Notices shows the same entries, under From TitanKeys.

## Send news

1. Add an entry to `entries.json`. Keep old entries only while they still matter.
2. Sign it on the build machine. The private key never goes into git:

   ```bash
   bun tools/announcements/sign.ts ~/build/titankeys/signing/announcements-ed25519.pem
   ```

3. Commit `entries.json` and `site/feed.json`, then publish the site: `bash tools/site/publish.sh`.

### A new release

After a release is out on Google Play and GitHub, tell people on older versions:

1. Write the release's entries. They come from the summary under `# <version>` in `release-notes.txt` (the line starting
   `> `):

   ```bash
   bun tools/announcements/release.ts 3.0.3
   ```

   It writes `release-3-0-3-play` (Play builds: "Auto-updates off? Update it in Play.", with Open Play) and
   `release-3-0-3-github` (GitHub builds: "Get it from Google Play and updates come by themselves.", with How to get it),
   both for the previous version and older (`maxVersion`), from now for 30 days. It removes older `release-*` entries,
   as only the latest release matters. It doesn't sign or publish.

   It also writes the `latest` block (below) for GitHub at once. Add `--play` once the release is live on Play, and run
   it again then: a Play build can't update until Play has it. Add `--critical` for a serious fix.
2. Check the entries, then sign and publish them as in steps 2 and 3 above.

Phones see it the next time they check, within a day. Test first with `"builds": ["debug"]`: only TitanKeys Debug shows
it. On the phone, `adb shell cmd jobscheduler run -f com.titankeys.debug 42001` makes the debug app check at once.

## An entry

```json
{
  "id": "v2-2-0",
  "title": "TitanKeys 2.2 is out",
  "text": "It swipes better. Get it from GitHub.",
  "action": { "label": "Get it", "url": "https://github.com/jasonlok000/titankeys/releases/latest" },
  "from": "2027-01-10T00:00:00Z",
  "until": "2027-02-10T00:00:00Z",
  "minVersion": "2.1.0",
  "maxVersion": "2.1.99",
  "builds": ["github"],
  "notify": true
}
```

- `id`: lower case letters, digits, dots and dashes. It never changes: the app remembers it for Snooze and Don't show
  again. A new message needs a new id.
- `title` (up to 80 characters) and `text` (up to 600).
- `action` (optional): a button with a `label` (up to 24 characters) and either an https `url` or an app `page` such as
  `/settings/contribute`.
- `from` and `until` (optional): UTC times. It shows from `from` and stops at `until`.
- `minVersion` and `maxVersion` (optional): the app versions it is for, both ends included.
- `builds`: some of `github`, `play` and `debug`.
- `notify` (optional, true at first): false shows it only on the News page.

The app refuses the whole feed if one entry breaks these rules, and so does the signing tool. It also refuses a feed
older than one that it already has, so an old signed feed cannot come back.

## The newest version

Since 3.0.4 (#137), the feed can say which version is newest for each build. An app on an older one shows the update notice
(#174): a short bubble above the bar, "TitanKeys 3.0.5 is out. Open TitanKeys.", and an Update row at the top of the app and
on Settings > Notices, until it updates. Apps from before 3.0.4 ignore it, and still get the release entries above; newer ones
don't notify those entries when the block names their build, as the notice says it.

```json
{
  "entries": [],
  "latest": {
    "github": { "version": "3.0.5", "url": "https://github.com/jasonlok000/titankeys/releases/tag/v3.0.5" },
    "play": { "version": "3.0.5", "critical": false }
  }
}
```

- The keys are builds: some of `github`, `play` and `debug`. Leave one out and that build shows no update notice.
- `version`: like `3.0.5`. The app compares it number by number with its own.
- `url` (optional): an https link, where a GitHub build updates. Without one, it opens the newest release. Play builds always
  open TitanKeys' Play listing.
- `critical` (optional, false at first): a serious fix, shown before any other update.
