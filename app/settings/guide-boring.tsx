import { Screen, Section, useSnapshot } from "ink";
import { state } from "../../lib/titankeys";
import { Topic } from "../../lib/topic";
import { noticesText } from "../../lib/connected-text";

/** Settings > Notices by its name, which lives in one place (lib/connected-text.ts). */
const NOTICES = `Settings > ${noticesText.title}`;

/**
 * The boring guide: every feature and setting, explained in words. The fun guide teaches the main gestures on the keys and ends by
 * pointing here, so anything that it leaves out belongs here.
 */
export default function BoringGuide() {
  // No nerd screen before it any more: the guide opens straight away (owner, 2026-11-16: "Remove the full screen popup nerd for
  // the boring guide").
  const result = useSnapshot(state);
  // The snippet start is the user's own: / unless they picked another.
  const settings = result.status === "ready" ? result.data : undefined;
  const start = settings?.snippetStart ?? "/";
  const startKey = settings ? settings.altKeys[start] : "G";
  const typeStart = !startKey ? `${start} is on the Sym panel.`
    : settings?.holdSymbols === false ? `${start} is Alt and ${startKey}.` : `${start} is Alt and ${startKey}, or hold ${startKey}.`;
  return <Screen title="The boring guide" subtitle="Every feature and every setting, in words. Enjoy, nerd.">
    <Section title="Start here">
      <Topic title="The fun guide">{"The fun guide teaches the main stuff right on the keys, a chapter at a time. Open it from Settings > Help and feedback > Guide. This one is for everything else."}</Topic>
      <Topic title="The front page">{"Open TitanKeys and you land on a place to type and swipe whatever you like. The line above the field suggests words if you want something to follow. Type fast and it shows your words a minute, and the screen warms up to orange. Guide and Settings are at the top."}</Topic>
    </Section>
    <Section title="Typing">
      <Topic title="Type like on any keyboard">{"Press the keys. Nothing to unlearn. When you press Space, TitanKeys fixes typos in the word you just typed. Don't want that? Turn off Fix typos as I type on your language's page in Settings > Languages."}</Topic>
      {/* F (2026-11-20). The route is English's page in Languages, its What gets fixed page, then Fix earlier words (#173). */}
      <Topic title="Fix earlier words">{"Sometimes the next word shows the one before was wrong. TitanKeys goes back and fixes it: their going → they're going, the are → they are, get dome food → get some food. It can even change a fix again if a later word shows it guessed wrong. It's on to start, in English only. With Only fix when sure on, it sticks to apostrophes and one-key slips. To switch it off, go to Settings > Languages > English > What gets fixed > Fix earlier words."}</Topic>
      <Topic title="The local LLM">{"Swipes, suggestions and typo fixes get help from a small LLM, DistilGPT-2, that runs right on your phone. It looks at the words before the cursor to guess what you mean. What you type never goes online and never trains any model. The one exception is Sharing, which is off until you agree: then examples of your swipes come to us to train the swipe models, with daily totals of how TitanKeys works."}</Topic>
      <Topic title="Capital at the start">{"At the start of a sentence, Shift turns on by itself, so the first letter's a capital. Your words stay on the bar, right where they were, and a small A in its corner shows that Shift is on. Want it lowercase? Press Shift once to turn it off. Rather do it all yourself? Turn off Capital letter to start a sentence on your language's page in Settings > Languages."}</Topic>
      <Topic title="Names keep their capitals">{"Names and words like iPhone keep their own capitals, swiped or typed."}</Topic>
      <Topic title="Full stop">{"Press Space twice for a full stop and a space. Turn it off with Double Space types a full stop on your language's page in Settings > Languages."}</Topic>
      <Topic title="Space after punctuation">{"Type a full stop and go straight on to the next word. The space goes in when you type its first letter. Same after , ; and :. Numbers, links and ... stay as you type them. Press Backspace right after to take the space back out. Pick one space, two or none in Space after a sentence, on your language's page in Settings > Languages, and turn off Space after , ; : there too."}</Topic>
      <Topic title="Shift and Alt">{"Press once for the next letter only. To cancel, press again after a pause. Want two quick presses to lock them? Turn on Press twice to lock Shift and Alt in Settings > Keys. When Shift is locked, the bar says Caps."}</Topic>
      <Topic title="Hold a letter for its symbol">{"Hold a letter and it turns into the symbol printed in its corner. Pick how long you hold in Hold a letter for its symbol, on your language's page in Settings > Languages, or turn it off there."}</Topic>
      <Topic title="English spelling">{"Colour or color? Pick British, American or Canadian spelling for suggestions and typo fixes in Settings > Languages > English."}</Topic>
      <Topic title="Password, email and number fields">{"These fields get no suggestions and no fixes, and swipes don't type there. The touchpad still moves the cursor, and the bar still shows Shift, Alt and Ctrl."}</Topic>
    </Section>
    <Section title="Swiping and touchpad">
      <Topic title="Swipe a word">{"Slide your finger across the letters of a word without pressing. Lift to type it, with a space after. Swipe the next one straight away."}</Topic>
      <Topic title="Wrong word?">{"Touch the right one on the bar. The bar always has the next best guesses, so one touch fixes a swipe that missed."}</Topic>
      <Topic title="Type by tapping the keys">{"Some keys type when you barely touch them, so you don't have to press them down. Pick which ones in Settings > Swiping and touchpad > Type by tapping the keys. Press a letter or Space there to add it."}</Topic>
      <Topic title="The touch zone">{"The touch zone is the part of the keys the touchpad can read: up to the middle of the outer keys on each side, and the middle of the top and bottom rows. Outside it, the touchpad can't read your finger well. The interactive guide dims everything outside the touch zone."}</Topic>
      <Topic title="Turn off swipe typing">{"Turn off Swipe to type words in Settings > Swiping and touchpad or in the quick settings. The touchpad stops typing words. Typing by tapping the keys and the Sym panel still work."}</Topic>
      <Topic title="Scroll assistant">{"The phone hijacks the touchpad with its own Scroll assistant: when you're not typing, the keys scroll the app. TitanKeys' creator can't stand it, so TitanKeys can block it. Turn it off with Scroll assistant in Settings > Swiping and touchpad or in the quick settings, and the touchpad only works in text fields. Until you touch that switch, it copies the phone's own setting. In a text field, the touchpad is all TitanKeys either way. Blocking it has a cost: away from the home screen, the shortcuts on the letter keys and the phone's shortcut on Space stop working, and in some apps Back takes two presses: the first lets go of the touchpad, the second goes back. To keep them on the home screen, turn on Keep the home screen's shortcuts."}</Topic>
    </Section>
    <Section title="The bar">
      <Topic title="Word suggestions">{"The bar above the keys shows words and spelling fixes as you type. Touch one to type it. The best guess is always in the middle, and the three places never move. A long word shrinks to fit its place. If it still doesn't fit, it shows the part where it differs from the others, like …mendations. Don't want the bar at all? Turn off Show the bar in Settings > The bar."}</Topic>
      {/* The keys named in pairs, I/K, O/L and P/Backspace (#67). F (docs/words-m1.md). */}
      <Topic title="The word menu">{"Hold a word on the bar for its menu. I/K moves the word up a step and O/L moves it down: Blocked, Not saved, Saved, Favourite. Saved means TitanKeys knows the word: it's in the dictionary, you typed it twice, or you saved it. Unsave takes a word out without blocking it, so typing it twice brings it back. Block keeps it out until you unblock it. Rest a finger on I/K or O/L to see what the press will do, then press. P/Backspace closes the menu."}</Topic>
      <Topic title="A selected word">{"Pick a word in your text and the bar shows it alone in the middle. Touch it for the same menu."}</Topic>
      {/* Key steps one action each, here and in The clipboard (#90). F (docs/words-m1.md). */}
      <Topic title="Your newest copy">{"Right after you copy something, the bar offers it. Touch it to paste. It goes away once you type on. Older copies are in the clipboard: press Sym, let go, then press A."}</Topic>
      <Topic title="Shift, Alt and Ctrl">{"When you press or hold Shift, Alt or Ctrl, the bar shows it in place of your words. Filled means you're holding the key, an outline means you pressed it once, and Caps means Shift is locked. Rest your finger on a key to see what it types. The only exception is the capital at the start of a sentence: that one keeps your words."}</Topic>
      <Topic title="Ctrl shortcuts">{"Hold Ctrl and the bar shows what each shortcut does. Press a key while you hold Ctrl to use it."}</Topic>
      <Topic title="Bar text size">{"Want the bar's words bigger or smaller? Settings > The bar > Bar text size has Smaller, Normal and Bigger. It changes the words, the word menu and the Shift, Alt and Ctrl chips, and the bar keeps its height. Everyone starts at Normal."}</Topic>
      <Topic title="Hide the bar">{"Don't want the bar in some app? Pick the apps in Settings > The bar > Hide the bar in these apps. To hide it everywhere, turn off Show the bar there. Either way, the keys, holds, Alt and the Sym panel still work."}</Topic>
    </Section>
    <Section title="Deleting">
      <Topic title="Delete a word">{"Flick left, fast, from Backspace or the keys next to it. The interactive guide shades where to aim. Or press Backspace while you hold Shift. Keep Backspace down to go on, word by word. Turn off Hold Shift + Backspace to delete a word in Settings > Keys and Shift + Backspace deletes one letter instead. A Shift you only tapped, or one that came on by itself, leaves Backspace as it is. Ctrl and Backspace deletes a word too, as on any Android keyboard, and fn works as Ctrl. Alt and Backspace deletes forward instead, the letter after the cursor, like Delete on a PC, and holding it keeps going. Turn off Alt + Backspace deletes forward in Settings > Keys to get Android's own, which deletes the whole line."}</Topic>
      <Topic title="Delete lots of words">{"Flick and keep your finger down. TitanKeys keeps deleting, word after word. Slide further out to go faster, or back onto Backspace to pause. Lift your finger or press a key to stop."}</Topic>
    </Section>
    <Section title="Cursor and picking text">
      <Topic title="Space gestures: tap a bit higher">{"The double and triple taps on Space work best a little higher up. The touch zone stops around the middle of Space, so a tap low on Space can go unfelt. Tap the top half of Space, or the keys right above it, from C to N. Anywhere as wide as Space, on those two rows, counts."}</Topic>
      <Topic title="Move the cursor">{"Tap Space twice, quickly, and keep your finger down after the second tap. Slide left or right. The cursor goes slowly near the middle and fast near the edges, and stops when you come back to the middle. You feel a stronger buzz each time it passes a space. Don't want it? Turn off Double Space moves the cursor in Settings > Gestures."}</Topic>
      <Topic title="Pick a word">{"Tap Space twice, lifting after each tap. That picks the word at the cursor."}</Topic>
      <Topic title="Pick more words">{"Tap Space three times to pick the word at the cursor. Keep your finger down after the third tap and slide to take more words. Lean back the other way to give them back, one at a time. Don't want it? Turn off Triple Space selects in Settings > Gestures."}</Topic>
    </Section>
    <Section title="Symbols and emoji">
      <Topic title="Alt symbols">{"Each letter has a symbol printed in its corner. Press Alt, then the letter, to type it. Or hold the letter, if that's on."}</Topic>
      {/* Every swipe on a panel says "on the keys", here, in Emoji and in The clipboard. F (docs/words-m1.md). */}
      <Topic title="The Sym panel">{"Press Sym for every other symbol. Each letter key shows one. Rest your finger on a key to mark it, then press it to type the symbol, and the panel closes. Q and A are empty, and P shows the page. For more, swipe up or down on the keys, or press Backspace or Enter. Swipe left or right on the keys to change group, or put your finger on the bottom row and slide to one."}</Topic>
      <Topic title="Emoji">{"Press Sym twice for emoji. Once you've used some, Recent comes first. Press a key to type its emoji. Swipe up or down on the keys for more, and left or right to change group. The marks along the bottom show the groups: touch one, or slide along the bottom row to it. Press Sym again to close the panel."}</Topic>
      <Topic title="Emoji by name">{"Type :smile: and you get 😄. After a colon and two letters, the bar shows emoji that match. Press Backspace right after to get the name back. Turn it off with Type :name: for an emoji in Settings > Symbols and emoji."}</Topic>
      <Topic title="Quick settings">{"With the panel open, press Alt for the quick settings. Rest your finger on a key to see its setting and whether it's on. Press the key to switch it. A dim key means off. O opens all settings, and K lists your keyboards so you can pick another. Press Alt to go back, or Sym to close."}</Topic>
    </Section>
    <Section title="Copy and paste">
      <Topic title="Copy, cut and paste">{"Pick some text, then hold fn and press C to copy, X to cut, or V to paste. fn works as Ctrl, so every Ctrl shortcut works with it."}</Topic>
      <Topic title="The clipboard">{"Press Sym, let go, then press A. Your last copies are there, newest first, a few to a page. Swipe up or down on the keys for more, and left or right for Pinned. Press a key to paste its clip. Enter pins clips so they stay. Backspace clears the ones that aren't pinned. Alt goes back to the symbols."}</Topic>
    </Section>
    <Section title="Shortcuts">
      <Topic title="Snippets">{`Type a shortcut like ${start}addr and press Space. It turns into your address, or whatever you saved for it. Press Backspace right after to get the shortcut back. ${typeStart} Make snippets in Settings > Snippets, where you can also pick another symbol for the start and back them up.`}</Topic>
      <Topic title="Next keyboard">{"Hold Alt and press Sym to switch to your next keyboard, as the globe key does on other phones. With the Sym panel open, Alt and Sym do their usual thing. The guide keeps its keyboard, so it does nothing there. Turn off Hold Alt + Sym for the next keyboard in Settings > Keys and Sym opens its panel as usual. Android's own keyboard switcher still changes keyboards."}</Topic>
      <Topic title="Exact typing for terminals (experimental)">{"In terminals, remote desktops and game streaming, like Termux, AnyDesk and Moonlight, every key goes straight to the app, exactly as you press it. TitanKeys doesn't fix or suggest anything there, and the touchpad types nothing. Add or remove apps in Settings > Keys > Exact typing for terminals (experimental)."}</Topic>
      <Topic title="Exact typing bar (experimental)">{"In those apps the bar shows Shift, Alt, Ctrl, Esc and Tab. Tap Shift, Alt or Ctrl to hold it for your next key, press and hold to lock it, and tap again to let go. They add to the keys you press: Shift on the keys and Esc on the bar sends Shift and Esc. Press Sym for the symbols, Sym again for the special keys (F1 to F12, Ins, Del, Home, End, PgUp, PgDn and the arrows), and Sym once more, Back or a swipe down to close. A swipe up on the bar or the touchpad opens the special keys. The tabs at the top show where you are. Swipe sideways, or rest a finger on the bottom row, to change the group, as on the Sym panel. Tap a key or a symbol to send it. Press and hold one to keep it down, and tap it again to let go. The panel stays open, and the keys you press still go to the app. With Alt sends Alt on, Alt, Shift and Ctrl go to the app as real modifiers, and symbols come from Sym or from holding a key."}</Topic>
    </Section>
    <Section title="Your words and privacy">
      <Topic title="New words">{"TitanKeys learns the new words you type, so it suggests them next time. Turn that off with Learn my words in Settings > Your words and privacy. Typing in password fields and private fields teaches it nothing."}</Topic>
      <Topic title="Saved and blocked words">{"Saved words always show up. Blocked words never do. Both lists are in Settings > Your words and privacy, where you can add or remove words. The word menu on the bar fills them too."}</Topic>
      <Topic title="Names from your contacts">{"Turn on Names from my contacts in Settings > Your words and privacy, and the names on your phone swipe right, with their capitals. They stay on your phone."}</Topic>
      <Topic title="Backup">{"Settings > Your words and privacy > Back up everything saves one file with your words, snippets, shorthand, app lists and settings. Keep it somewhere safe. Restore brings it back, on this phone or a new one: your settings change to the backup's, and its words and lists join yours. Remove learned words wipes everything TitanKeys learned from you."}</Topic>
    </Section>
    <Section title="Look and feel">
      <Topic title="Feel the keys">{"A little buzz for each key your swipe crosses, so you can swipe without looking. Pick what buzzes, or turn it all off, in Settings > Look and feel > Haptics."}</Topic>
      <Topic title="Accent colour">{"A few small marks are orange, like the key under your finger. Want another colour, or none? Pick one in Settings > Look and feel > Accent colour."}</Topic>
    </Section>
    <Section title={`${noticesText.title}, news and sharing`}>
      <Topic title={noticesText.title}>{`When something needs you, like swiping being off in an app or a new version, a short note shows just above the bar as a text box opens, ending in Open TitanKeys. It goes as soon as you type, you can't tap it, and it shows once a day at most. Open TitanKeys and it's in ${NOTICES}: tap it to fix it, or Dismiss it and it's gone. If it happens again, it shows again.`}</Topic>
      <Topic title="News">{`TitanKeys can tell you about a new version and anything else worth knowing. It checks the TitanKeys website once a day, and when you open TitanKeys, and sends nothing about you. News shows as a silent notification, never while you type, with Snooze and Don't show again. ${NOTICES} has the same news, and a switch to turn it off under Notify me.`}</Topic>
      <Topic title="Sharing">{"If you agree, TitanKeys sends us examples of your swipes and daily totals of how its features worked, such as fixes undone or swipes retyped, and we use them to make TitanKeys better on every Titan 2 Elite. Never what you type. It's off until you agree, and you see what's shared first. It's all encrypted on your phone. Swipes go on Wi-Fi; the totals once a day. You can stop and delete it all any time in Settings > Your words and privacy > Sharing, where What's shared lists every total. The interactive guide asks once, near its end."}</Topic>
      <Topic title="Record a bug">{"Got a bug that's hard to explain? Settings > Help and feedback > Send feedback > Record a bug. Press Record, do the thing, come back and press Stop. You see what's in it, then send it to us if you like. Nothing goes until you press Send. Record a bug and the screen also makes a video of your screen."}</Topic>
      <Topic title="Send feedback">{"Settings > Help and feedback > Send feedback. Tell us what broke, or what you'd love."}</Topic>
    </Section>
    <Section title="Problems">
      <Topic title="Check the setup">{"Something fucked up? Nine times out of ten it's Setup. Settings > Help and feedback > Setup, make every step say Done."}</Topic>
      <Topic title="Messed up your settings">{"Changed so much you can't find your way back? At the bottom of Settings: Reset most things puts every switch and choice back how it started, and your words, snippets, shorthand and app lists stay. Reset literally everything wipes all of that too, like a fresh install. What you already shared stays on our side until you delete it in Settings > Your words and privacy > Sharing."}</Topic>
      <Topic title="Sym doesn't open the panel">{"In phone Settings > Shortcut keys, pick Sym key > Programmable key > Sym key. Setup, in Settings > Help and feedback, checks it and takes you there."}</Topic>
      <Topic title="fn doesn't work as Ctrl">{"In phone Settings > Shortcut keys, pick fn key > Programmable key > Ctrl key. Not Sym key or Tab key. Setup, in Settings > Help and feedback, checks it and takes you there."}</Topic>
      <Topic title="Swiping doesn't work in an app">{`${NOTICES} says so, naming the app, and Settings > Help and feedback > Setup lists them all. Tap Open Scroll assistant, then find the app and pick Sliding Mode 1. Keep an app off Sliding Mode 1 on purpose? Tap Dismiss. An app goes on the list after confirmed readings in two separate fields you used. It comes off as soon as TitanKeys sees Sliding Mode 1.`}</Topic>
      <Topic title="Back takes two presses">{"Turn TitanKeys Keyboard on in Accessibility. Settings > Help and feedback > Setup has the step."}</Topic>
    </Section>
  </Screen>;
}
