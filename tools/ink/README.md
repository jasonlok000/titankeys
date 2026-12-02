# TitanKeys's Ink patch

`titankeys.patch` adds what the Settings screens need to [Ink](https://github.com/No-Scrolling/ink), on top of Ink 8a833ad. Apply it to the Ink checkout beside TitanKeys before you build:

```bash
cd ../ink && git apply ../titankeys/tools/ink/titankeys.patch
```

It adds:

- An `accent` theme colour, for screen titles, section titles and field values.
- `tone` on `Text`: `"muted"` for notes, `"accent"` for what stands out.
- Wrapped descriptions: a switch's description always wraps, and a row's wraps with `wrapSubtitle`.
- Wrapped titles and rows: a large screen title wraps instead of ending in …, and an inline field's label wraps beside a
  short value, with a clear gap, instead of running into it. A long value still wraps under the label.
- A screen's `note` at the theme's subtitle size, so fine print is never smaller than a subtitle.
- A short fade under the header, so content scrolls away softly instead of being cut.
- `setRouteParents`, so a link into a Settings page lands with its parent pages under it, and ← goes up. A page opened from
  another page in the same tree opens over it, so Back goes back to where it was opened from (a page reached from more than
  one place, #178), and a page already in the stack is gone back to instead of opened twice.
- `badge` on `Toggle`, `Field` and `Row`: a small pill in the accent colour after the name, such as "NEW" on a new setting
  (#146). The name wraps early enough to leave room for it, and TalkBack reads it after the name.
- `appBaseContext`, which the app defines beside `createAppNativeAdapters`: the activity's base context, so TitanKeys can keep
  Ink's activity at fixed sizes whatever the phone's display size or font size.
- `autoCapitalise={false}` on `TextInput`: the field asks the keyboard for no capitals. Ink always asked for a capital at each
  sentence, so the prop did nothing before.
- `appPressHaptic`, beside it: the app can play its own haptic for a press, or none, in place of Android's stock click.
- A focused field clipped under the header: Android draws a focused field with its own text box over Ink's page, and Ink
  placed it with no clip, so typed text drew over a pinned title once the field scrolled under it. The editor now shows only
  what's inside the scrolling area, as the page's own text does, and hides its cursor once none of it is.
- No Light Phone receiver: Ink adds `InkLightSdkReceiver`, the Light Phone SDK's marker, exported behind a permission named
  "normal" that nothing defines. TitanKeys runs on the Titan, not a Light Phone, so the patch takes it out of the manifest.
