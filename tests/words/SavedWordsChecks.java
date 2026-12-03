package com.titankeys.engine;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.util.Arrays;

public final class SavedWordsChecks {
    public static void main(String[] args) throws Exception {
        int day = 20000;
        LanguageHabits words = new LanguageHabits();
        words.add("Atlas", day);
        check(words.active(day).size() == 1, "An added word must be active immediately");
        check(words.restoreCase("atlas", day).equals("Atlas"), "Keep the entered spelling");
        words.add("ATLAS", day);
        check(words.entries().size() == 1, "Adding another spelling must not duplicate a word");
        words.regret("atlas");
        words.regret("atlas");
        check(words.active(day).isEmpty(), "The word must be held before testing reactivation");
        words.add("Atlas", day + 28);
        check(words.active(day + 28).size() == 1, "Explicitly adding a held word must reactivate it");
        words.add("O’Brien", day + 28);

        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        words.write(new DataOutputStream(bytes));
        LanguageHabits restored = new LanguageHabits();
        restored.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
        check(Arrays.equals(restored.spellings(day + 28), new String[] { "Atlas", "O'Brien" }),
                "Added spellings and apostrophes must survive a reload");
        check(restored.active(day + 28).size() == 2, "Added words must remain active after a reload");
        for (String invalid : new String[] { "", "a", "two words", "word1", "abcdefghijklmnopqrstuvwxyz" }) {
            try {
                restored.add(invalid, day + 28);
                throw new AssertionError("Accepted invalid word: " + invalid);
            } catch (IllegalArgumentException expected) {
                check(restored.entries().size() == 2, "Invalid input must leave saved words unchanged");
            }
        }
        restored.remove("atlas");
        check(Arrays.equals(restored.spellings(day + 28), new String[] { "O'Brien" }), "Added words must be removable");
        checkLearning(day);
        checkGraduation(day);
        System.out.println("Saved word checks passed");
    }

    private static void checkLearning(int day) throws Exception {
        LanguageHabits words = new LanguageHabits();
        words.typed("becuase", day, true);
        check(words.spellings(day).length == 0, "A word typed once must not show in the list");
        words.typed("becuase", day, true);
        words.untyped("becuase", day);
        words.untyped("becuase", day);
        check(words.entries().isEmpty(), "A typo that the user deleted must leave no trace");

        words.typed("Zorbly", day, true);
        check(words.spellings(day).length == 0, "A new word typed once must not show in the list");
        // The word menu's Forget is only for a learned word, one TitanKeys suggests (owner, 2026-11-13). A word typed once is
        // still gathering evidence: Forget would still take it out, but it isn't learned.
        check(words.typedWords().contains("zorbly"), "A word typed once is in the list, gathering evidence");
        check(!words.learnedWords(day).contains("zorbly"), "A word typed once isn't learned");
        words.typed("Zorbly", day, true);
        check(Arrays.equals(words.spellings(day), new String[] { "Zorbly" }), "A word typed 2 times must show in the list");
        check(words.learnedWords(day).contains("zorbly"), "A word typed 2 times is learned");
        check(!words.learnedWords(day + 30).contains("zorbly"), "A learned word that faded isn't learned any more");
        LanguageHabits savedLater = new LanguageHabits();
        savedLater.typed("Zorbly", day, true);
        savedLater.add("Zorbly", day);
        check(!savedLater.learnedWords(day).contains("zorbly") && savedLater.addedWords().contains("zorbly"),
                "A candidate you saved is saved, not learned");
        check(words.active(day + 29).size() == 1, "A learned word must stay active for a month");
        check(words.active(day + 30).isEmpty() && words.spellings(day + 30).length == 0,
                "A learned word that is not used for a month must fade");

        words.typed("qwop", day, true);
        words.typed("plim", day + 30, true);
        check(words.entries().stream().noneMatch(entry -> entry.word.equals("qwop")), "A faded candidate must be deleted");

        words.add("Liv", day);
        words.untyped("liv", day);
        check(words.active(day + 3650).stream().anyMatch(entry -> entry.word.equals("liv")), "An added word must never fade");
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        words.write(new DataOutputStream(bytes));
        LanguageHabits reloaded = new LanguageHabits();
        reloaded.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
        check(Arrays.asList(reloaded.spellings(day + 3650)).contains("Liv"), "An added word must never fade after a reload");
    }

    /**
     * #184 (owner, 2026-12-02): a learned word used at least 5 times on at least 3 different days becomes a saved word, as if
     * added in Settings: it never fades, it's never pushed out of the 1,000-word list, and it can still be removed.
     */
    private static void checkGraduation(int day) throws Exception {
        LanguageHabits words = new LanguageHabits();
        for (int i = 0; i < 10; i++) words.typed("Brekkie", day, true);
        check(!words.addedWords().contains("brekkie"), "10 uses on one day don't graduate: a typo in one chat stays learned");
        words.typed("Brekkie", day + 1, true);
        check(!words.addedWords().contains("brekkie"), "Two days don't graduate");
        words.typed("Brekkie", day + 2, true);
        check(words.addedWords().contains("brekkie") && !words.learnedWords(day + 2).contains("brekkie"),
                "Used 5 times or more on 3 days, a learned word is saved, as if added in Settings");
        check(words.active(day + 3650).stream().anyMatch(entry -> entry.word.equals("brekkie")), "A graduated word never fades");

        LanguageHabits slow = new LanguageHabits();
        slow.typed("Zorp", day, true);
        slow.typed("Zorp", day + 1, true);
        slow.typed("Zorp", day + 2, true);
        slow.typed("Zorp", day + 3, true);
        check(!slow.addedWords().contains("zorp"), "4 uses on 4 days don't graduate");
        slow.confirm("zorp", day + 4);
        check(slow.addedWords().contains("zorp"), "A swiped word kept counts as a use too: 5 on 5 days graduates");

        // The use that would graduate it, deleted straight away, takes the graduation back.
        LanguageHabits undone = new LanguageHabits();
        for (int d = 0; d < 2; d++) { undone.typed("Grokky", day + d, true); undone.typed("Grokky", day + d, true); }
        undone.typed("Grokky", day + 2, true);
        check(undone.addedWords().contains("grokky"), "The fifth use, on a third day, graduates it");
        undone.untyped("grokky", day + 2);
        check(!undone.addedWords().contains("grokky") && undone.typedWords().contains("grokky"),
                "Deleting the use that graduated a word straight away keeps it learned, not saved");

        // Distinct days survive a reload, and so does the graduation.
        LanguageHabits half = new LanguageHabits();
        half.typed("Snorkly", day, true);
        half.typed("Snorkly", day + 1, true);
        half.typed("Snorkly", day + 1, true);
        half = reload(half);
        half.typed("Snorkly", day + 1, true);
        check(!half.addedWords().contains("snorkly"), "The same day counts once, also after a reload");
        half.typed("Snorkly", day + 5, true);
        check(half.addedWords().contains("snorkly"), "A third day graduates it");
        half = reload(half);
        check(half.addedWords().contains("snorkly") && half.active(day + 3650).size() == 1, "A graduated word stays saved after a reload");
        half.remove("snorkly");
        check(half.entries().isEmpty(), "A graduated word can still be removed");
        // A word saved before #184 (version 6, no uses or days) keeps its counts, as uses on one day: two more days graduate it.
        ByteArrayOutputStream version6 = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(version6);
        out.writeInt(6); out.writeInt(1);
        out.writeUTF("glorp"); out.writeInt(0); out.writeInt(0); out.writeInt(day); out.writeBoolean(false);
        out.writeBoolean(true); out.writeInt(4); out.writeInt(0); out.writeInt(0); out.writeUTF("glorp"); out.writeBoolean(false);
        LanguageHabits old = new LanguageHabits();
        old.read(new DataInputStream(new ByteArrayInputStream(version6.toByteArray())));
        check(old.learnedWords(day).contains("glorp"), "An older learned word is still learned");
        old.typed("glorp", day + 1, true);
        check(!old.addedWords().contains("glorp"), "An older word's counts are one day's");
        old.typed("glorp", day + 2, true);
        check(old.addedWords().contains("glorp"), "An older word graduates once used on 2 more days");

        // Saved words, graduated or added, are never pushed out of a full list; learned ones are, as before.
        LanguageHabits full = new LanguageHabits();
        full.add("Keeper", day);
        for (int d = 0; d < 3; d++) { full.typed("Grad", day + d, true); full.typed("Grad", day + d, true); }
        for (int i = 0; full.entries().size() < LanguageHabits.LIMIT; i++) full.typed(name(i), day + 2, true);
        for (int i = 0; i < 50; i++) full.typed(name(5000 + i), day + 3, true);
        check(full.addedWords().contains("keeper") && full.addedWords().contains("grad"), "A full list never pushes out a saved word");

        // A list full of words saved by use still learns: the one used longest ago goes, never a word saved by hand (code review,
        // 2026-12-03: it filled up for good).
        LanguageHabits graduates = new LanguageHabits();
        graduates.add("Keeper", day);
        for (int i = 0; graduates.entries().size() < LanguageHabits.LIMIT; i++)
            for (int d = 0; d < 3; d++) { graduates.typed(name(i), day + i + d, true); graduates.typed(name(i), day + i + d, true); }
        check(graduates.addedWords().size() == LanguageHabits.LIMIT, "The list is full of saved words");
        graduates.typed("newcomer", day + 5000, true);
        check(graduates.entries().stream().anyMatch(entry -> entry.word.equals("newcomer")), "A new word is still learned");
        check(graduates.addedWords().contains("keeper"), "The word saved by hand stays");
        check(!graduates.addedWords().contains(name(0)), "The word saved by use longest ago goes");
    }

    /** A made-up word of letters only, different for each [index]. */
    private static String name(int index) {
        StringBuilder text = new StringBuilder("zq");
        for (int n = index; n > 0 || text.length() == 2; n /= 26) text.append((char) ('a' + n % 26));
        return text.toString();
    }

    private static LanguageHabits reload(LanguageHabits words) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        words.write(new DataOutputStream(bytes));
        LanguageHabits reloaded = new LanguageHabits();
        reloaded.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
        return reloaded;
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
