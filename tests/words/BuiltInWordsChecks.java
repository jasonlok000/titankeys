package com.titankeys.engine;

/**
 * Built-in product words (#131): TitanKeys and TitanTools stay known to swipe and typing, with their capitals.
 */
public final class BuiltInWordsChecks {
    public static void main(String[] args) {
        same(BuiltInWords.spelling("titankeys"), "TitanKeys", "TitanKeys is built in");
        same(BuiltInWords.spelling("titantools"), "TitanTools", "TitanTools is built in (#131)");
        same(BuiltInWords.SPELLINGS.size(), 2, "Only the product names are built in");
        same(ProperNames.restore("titankeys"), "TitanKeys", "Lowercase titankeys restores its capitals");
        same(ProperNames.restore("titantools"), "TitanTools", "Lowercase titantools restores its capitals");
        same(ProperNames.restore("Titantools"), "Titantools", "A mixed form already typed is left alone");
        same(ProperNames.restore("hello"), "hello", "Ordinary words are unchanged");
        System.out.println("Built-in words checks passed");
    }

    private static void same(Object actual, Object expected, String message) {
        if (!java.util.Objects.equals(actual, expected)) {
            throw new AssertionError(message + "\n  expected: " + expected + "\n  actual:   " + actual);
        }
    }
}
