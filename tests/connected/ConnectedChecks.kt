package com.titankeys.connected

import java.io.File
import java.nio.file.Files
import java.security.KeyPairGenerator
import java.security.Signature
import java.time.Instant
import java.util.Base64
import java.util.Random

/** Checks the connected features' parts that need no Android: JSON, signatures, the feed rules, sealing and the queue. */
fun main(args: Array<String>) {
    json()
    ed25519()
    feedRules()
    publishedFeed()
    seal(args.getOrNull(0))
    queue()
    example()
    dailyCounts()
    println("Connected checks passed")
}

private fun must(condition: Boolean, message: String) {
    if (!condition) throw AssertionError(message)
}

private fun same(actual: Any?, expected: Any?, message: String) {
    if (actual != expected) throw AssertionError("$message\n  expected: $expected\n  actual:   $actual")
}

private fun fails(message: String, block: () -> Unit) {
    try {
        block()
    } catch (error: Exception) {
        return
    }
    throw AssertionError(message)
}

private fun hex(text: String) = ByteArray(text.length / 2) { text.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

private fun json() {
    @Suppress("UNCHECKED_CAST")
    val value = Json.parse("""{"a":[1,2.5,-3e2,true,false,null],"b":"x\"\\\/\né😀","c":{}}""") as Map<String, Any?>
    same(value["a"], listOf(1.0, 2.5, -300.0, true, false, null), "JSON lists and numbers")
    same(value["b"], "x\"\\/\né😀", "JSON escapes")
    same(value["c"], emptyMap<String, Any?>(), "An empty object")
    same(Json.parse(Json.quote("a\"b\\c\n\u0001 ")), "a\"b\\c\n\u0001 ", "Quoting reads back")
    same(Json.number(Double.NaN), "null", "NaN has no JSON form")
    same(Json.number(3.0), "3", "Whole numbers have no point")
    for (bad in listOf("", "{", "[1,]", "{\"a\":1,}", "{\"a\":1}x", "\"\u0001\"", "{\"a\":1,\"a\":2}", "01x", "[" .repeat(40) + "]".repeat(40)))
        fails("Bad JSON must fail: $bad") { Json.parse(bad) }
}

/** Both verifiers must agree: the platform's (the JDK here, Conscrypt on the phone) and the app's own fallback. */
private fun bothVerify(key: ByteArray, message: ByteArray, signature: ByteArray, expected: Boolean, what: String) {
    same(Ed25519.verifyPlatform(key, message, signature), expected, "Platform verifier: $what")
    same(Ed25519.verifyOwn(key, message, signature), expected, "Own verifier: $what")
    same(Ed25519.verify(key, message, signature), expected, "Verifier in use: $what")
    same(Ed25519.lastVerifier, Ed25519.Verifier.PLATFORM, "The platform verifier comes first where it exists")
}

private fun ed25519() {
    // RFC 8032, section 7.1, tests 1 and 2.
    val vectors = listOf(
        Triple("d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a", "",
            "e5564300c360ac729086e2cc806e828a84877f1eb8e5d974d873e065224901555fb8821590a33bacc61e39701cf9b46bd25bf5f0595bbe24655141438e7a100b"),
        Triple("3d4017c3e843895a92b70aa74d1b7ebc9c982ccf2ec4968cc0cd55f12af4660c", "72",
            "92a009a9f0d4cab8720e820b5f642540a2b27b5416503f8fb3762223ebdb69da085ac1e43e15996e458f3613d0f11d8c387b2eaeb4302aeeb00d291612bb0c00"),
    )
    for ((key, message, signature) in vectors) {
        bothVerify(hex(key), hex(message), hex(signature), true, "RFC 8032 vector")
        for (at in listOf(0, 10, 31, 32, 50, 63)) {
            val changed = hex(signature).also { it[at] = (it[at].toInt() xor 1).toByte() }
            bothVerify(hex(key), hex(message), changed, false, "signature byte $at changed")
        }
        bothVerify(hex(key), hex(message) + byteArrayOf(1), hex(signature), false, "a byte added to the message")
        val otherKey = hex(key).also { it[5] = (it[5].toInt() xor 1).toByte() }
        bothVerify(otherKey, hex(message), hex(signature), false, "a changed key")
    }
    // Signatures from Java's own Ed25519, for many keys and messages.
    val random = Random(7)
    repeat(12) { round ->
        val pair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()
        val public = Ed25519.publicKeyFromSpki(pair.public.encoded)
        val message = ByteArray(round * 37).also(random::nextBytes)
        val signer = Signature.getInstance("Ed25519")
        signer.initSign(pair.private)
        signer.update(message)
        val signature = signer.sign()
        bothVerify(public, message, signature, true, "a Java signature, round $round")
        val other = Ed25519.publicKeyFromSpki(KeyPairGenerator.getInstance("Ed25519").generateKeyPair().public.encoded)
        bothVerify(other, message, signature, false, "another key, round $round")
        if (message.isNotEmpty()) {
            val at = random.nextInt(message.size)
            val changed = message.copyOf().also { it[at] = (it[at].toInt() xor 0x40).toByte() }
            bothVerify(public, changed, signature, false, "a changed message, round $round")
        }
    }
    // S must be below the group order, or a signature could be changed and still pass.
    val (key, message, signature) = vectors[0]
    val high = hex(signature).also { it[63] = (it[63].toInt() or 0xF0).toByte() }
    bothVerify(hex(key), hex(message), high, false, "S too large")
    must(!Ed25519.verify(ByteArray(31), ByteArray(0), hex(signature)), "A short key must fail")
}

private val FEED_KEY: ByteArray by lazy {
    val source = File("android/kotlin/com/titankeys/connected/Connected.kt").readText()
    val key = Regex("FEED_KEY = \"([A-Za-z0-9+/=]+)\"").find(source)!!.groupValues[1]
    Ed25519.publicKeyFromSpki(Base64.getDecoder().decode(key))
}

private fun feed(entries: String, issued: String = "2026-11-10T12:00:00Z") = """{"version":1,"issued":"$issued","entries":[$entries]}"""

private const val ENTRY = """{"id":"v2-1","title":"TitanKeys 2.1 is out","text":"Get it on GitHub.","action":{"label":"Get it","url":"https://example.com/x"},"from":"2026-11-01T00:00:00Z","until":"2026-12-01T00:00:00Z","minVersion":"2.0.0","maxVersion":"2.0.9","builds":["github"]}"""

/** The newest version by build (#137): read, compared with the app's own, and refused whole when it's wrong. */
private fun latest() {
    same(Feed.read(feed(ENTRY)).latest, emptyMap<String, Feed.Latest>(), "A feed from before 3.0.4 has no latest")
    val block = """"latest":{"github":{"version":"3.0.5","url":"https://example.com/v3.0.5"},"play":{"version":"3.0.4","critical":true}}"""
    val contents = Feed.read(feed(ENTRY).dropLast(1) + ",$block}")
    same(contents.latest["github"], Feed.Latest("3.0.5", false, "https://example.com/v3.0.5"), "GitHub's newest, with its page")
    same(contents.latest["play"], Feed.Latest("3.0.4", true, null), "Play's newest, critical")
    same(Feed.newer(contents, "3.0.3", "github")?.version, "3.0.5", "Behind on GitHub")
    same(Feed.newer(contents, "3.0.5", "github"), null, "Up to date")
    same(Feed.newer(contents, "3.0.6", "github"), null, "Newer than the feed, as a test build can be")
    same(Feed.newer(contents, "3.0.4", "play"), null, "Play hasn't got 3.0.5 yet, so a Play build isn't told")
    same(Feed.newer(contents, "3.0.3", "debug"), null, "A build the block leaves out is never told")
    for (bad in listOf(""""latest":{"store":{"version":"3.0.5"}}""", """"latest":{"github":{"version":"three"}}""",
        """"latest":{"github":{"version":"3.0.5","url":"http://x"}}""", """"latest":{"github":{"version":"3.0.5","critical":"yes"}}""",
        """"latest":{"github":"3.0.5"}"""))
        same(Feed.read(feed(ENTRY).dropLast(1) + ",$bad}").latest, emptyMap<String, Feed.Latest>(),
            "A latest build this version can't read is left out, and the feed still reads: $bad")
    val mixed = Feed.read(feed(ENTRY).dropLast(1) + ""","latest":{"store":{"version":"3.0.5"},"github":{"version":"3.0.5"}}}""")
    same(mixed.latest.keys, setOf("github"), "An unknown build next to a known one leaves only the known one")
}

private fun feedRules() {
    val contents = Feed.read(feed(ENTRY))
    same(contents.issued, Instant.parse("2026-11-10T12:00:00Z").toEpochMilli(), "The issue time")
    val entry = contents.entries.single()
    same(entry.action, Feed.Action("Get it", "https://example.com/x", null), "The action")
    must(entry.notify, "Entries notify unless they say not to")
    val now = Instant.parse("2026-11-15T00:00:00Z").toEpochMilli()
    must(Feed.applies(entry, now, "2.0.0", "github"), "It applies in its range")
    must(!Feed.applies(entry, now, "2.1.0", "github"), "A newer version is outside the range")
    must(!Feed.applies(entry, now, "1.9", "github"), "An older version is outside the range")
    must(!Feed.applies(entry, now, "2.0.0", "play"), "Another build does not get it")
    must(!Feed.applies(entry, Instant.parse("2026-12-01T00:00:00Z").toEpochMilli(), "2.0.0", "github"), "It ends at its until time")
    must(!Feed.applies(entry, Instant.parse("2026-10-31T00:00:00Z").toEpochMilli(), "2.0.0", "github"), "It starts at its from time")
    same(Feed.compareVersions("2.10.0", "2.9"), 1, "Versions compare by number")
    same(Feed.compareVersions("2.1", "2.1.0"), 0, "Missing parts are zero")
    same(Feed.compareVersions("2.1.0-beta", "2.1.0"), 0, "Text after the numbers is ignored")
    val bad = listOf(
        ENTRY.replace("\"v2-1\"", "\"V2 1\""),
        ENTRY.replace("https://example.com/x", "http://example.com/x"),
        ENTRY.replace("\"url\":\"https://example.com/x\"", "\"url\":\"https://example.com/x\",\"page\":\"/settings\""),
        ENTRY.replace("[\"github\"]", "[\"store\"]"),
        ENTRY.replace("[\"github\"]", "[]"),
        ENTRY.replace("\"2.0.0\"", "\"two\""),
        ENTRY.replace("Get it on GitHub.", "x".repeat(601)),
        ENTRY.replace("2026-11-01T00:00:00Z", "soon"),
    )
    // An entry this version can't read is skipped, and the rest of the feed still reads (owner, 2026-12-03).
    for (text in bad) {
        val read = Feed.read(feed("$text,${ENTRY.replace("\"v2-1\"", "\"good\"")}"))
        same(read.entries.map { it.id }, listOf("good"), "A bad entry is skipped, the good one kept: $text")
        must(Feed.lastSkipped.size == 1, "The skipped entry is noted: $text")
    }
    fails("Two entries with the same id still make the feed fail") { Feed.read(feed("$ENTRY,$ENTRY")) }
    fails("A feed of another version must fail") { Feed.read(feed(ENTRY).replace("\"version\":1", "\"version\":2")) }
    latest()
    // An envelope signed by another key, or changed after signing, fails whole.
    val pair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()
    val text = feed(ENTRY)
    val signer = Signature.getInstance("Ed25519")
    signer.initSign(pair.private)
    signer.update(text.toByteArray())
    val signature = Base64.getEncoder().encodeToString(signer.sign())
    val envelope = """{"format":"titankeys-feed-1","feed":${Json.quote(text)},"signature":"$signature"}"""
    same(Feed.open(envelope, Ed25519.publicKeyFromSpki(pair.public.encoded)).entries.size, 1, "A good envelope opens")
    fails("The app's key must refuse a feed signed by another key") { Feed.open(envelope, FEED_KEY) }
    fails("A changed feed must fail") { Feed.open(envelope.replace("Get it on GitHub.", "Get it here."), Ed25519.publicKeyFromSpki(pair.public.encoded)) }
    fails("Another format must fail") { Feed.open(envelope.replace("titankeys-feed-1", "titankeys-feed-2"), Ed25519.publicKeyFromSpki(pair.public.encoded)) }
}

/** The feed on the website was signed by the tools with the real key, so the app's code must open it. */
private fun publishedFeed() {
    val envelope = File("site/feed.json").readText()
    val contents = Feed.open(envelope, FEED_KEY)
    must(contents.entries.isNotEmpty(), "The published feed has entries")
    // Its exact signed text, checked by both verifiers, and refused by both with any one byte changed.
    @Suppress("UNCHECKED_CAST")
    val outer = Json.parse(envelope) as Map<String, Any?>
    val text = (outer["feed"] as String).toByteArray()
    val signature = Base64.getDecoder().decode(outer["signature"] as String)
    bothVerify(FEED_KEY, text, signature, true, "the published feed")
    for (at in listOf(0, text.size / 2, text.size - 1)) {
        val changed = text.copyOf().also { it[at] = (it[at].toInt() xor 1).toByte() }
        bothVerify(FEED_KEY, changed, signature, false, "the published feed with byte $at changed")
    }
    // Whatever the feed holds now: its first title, changed (it once held a "Test news" card).
    val title = contents.entries.first().title
    must(envelope.contains(title), "The published feed's text holds its first title")
    fails("A changed published feed must fail whole") { Feed.open(envelope.replace(title, "$title!"), FEED_KEY) }
}

private fun seal(openTool: String?) {
    val pair = KeyPairGenerator.getInstance("XDH").generateKeyPair()
    val plain = Example.batch("2b7e1516-28ae-4d2a-a6d2-abf7158809cf", listOf("""{"v":1}""")).toByteArray()
    val sealed = Seal.seal(plain, pair.public.encoded)
    same(String(sealed.copyOfRange(0, 4)), "TKC1", "Sealed batches start with TKC1")
    must(!String(sealed).contains("contributor"), "A sealed batch must not show its text")
    same(String(Seal.open(sealed, pair.private.encoded, pair.public.encoded)), String(plain), "A sealed batch opens with the right key")
    val other = KeyPairGenerator.getInstance("XDH").generateKeyPair()
    fails("Another key must not open it") { Seal.open(sealed, other.private.encoded, other.public.encoded) }
    val changed = sealed.copyOf().also { it[it.size - 20] = (it[it.size - 20].toInt() xor 1).toByte() }
    fails("A changed batch must not open") { Seal.open(changed, pair.private.encoded, pair.public.encoded) }
    val changedHeader = sealed.copyOf().also { it[10] = (it[10].toInt() xor 1).toByte() }
    fails("A changed header must not open") { Seal.open(changedHeader, pair.private.encoded, pair.public.encoded) }
    must(!Seal.seal(plain, pair.public.encoded).contentEquals(sealed), "Each batch has its own key and nonce")
    // The app's real key must be an X25519 key that seals.
    val source = File("android/kotlin/com/titankeys/connected/Connected.kt").readText()
    val appKey = Base64.getDecoder().decode(Regex("CONTRIBUTION_KEY = \"([A-Za-z0-9+/=]+)\"").find(source)!!.groupValues[1])
    must(Seal.seal(plain, appKey).size > Seal.HEADER_BYTES, "The app's contribution key seals")
    // Hand a batch to the owner's tool, which must open it the same way.
    if (openTool != null) {
        val folder = Files.createTempDirectory("seal").toFile().also { it.deleteOnExit() }
        File(folder, "batch.tkc").writeBytes(sealed)
        File(folder, "key.pem").writeText("-----BEGIN PRIVATE KEY-----\n" + Base64.getMimeEncoder().encodeToString(pair.private.encoded) + "\n-----END PRIVATE KEY-----\n")
        File(folder, "expected.json").writeBytes(plain)
        // And a day of Sharing's totals (#96), closed by the app's own DailyCounts and sealed as Counts.upload seals it, for the
        // owner's counts tool to open and add up.
        val days = File(folder, "counts").apply { mkdirs() }
        var today = "2026-11-30"
        val counts = DailyCounts(File(folder, "counts.json"), { today }, { "9f2c41e07b3d4a5c8e1f6a2b3c4d5e6f" },
            { mapOf("app" to "3.0.4", "build" to "play", "android" to "15", "phone" to "Titan 2 Elite", "models" to "2") })
        counts.add("autocorrect.made", 3)
        counts.add("swipe.kept.5-7")
        today = "2026-12-01"
        val day = counts.due().single()
        File(days, "1.tkd").writeBytes(Seal.seal(day.json.toByteArray(Charsets.UTF_8), pair.public.encoded))
        File(folder, "expected-day.json").writeText(day.json)
        File(openTool).writeText(folder.absolutePath)
    }
}

private fun queue() {
    val folder = Files.createTempDirectory("queue").toFile().also { it.deleteOnExit() }
    val queue = ContributionQueue(folder, 4000)
    same(queue.count(), 0, "A new queue is empty")
    same(queue.oldest(1000), emptyList<String>(), "Nothing to send")
    for (i in 0 until 10) queue.add("""{"n":$i,"pad":"${"x".repeat(80)}"}""")
    same(queue.count(), 10, "Ten examples wait")
    same(queue.oldest(250).size, 2, "A batch holds what fits")
    same(queue.oldest(10).size, 1, "A batch always holds at least one")
    queue.removeSent(queue.oldest(250) + queue.oldest(1000).drop(2).take(1))
    same(queue.count(), 7, "Sent examples leave the queue")
    must(queue.oldest(1000).first().startsWith("""{"n":3,"""), "The oldest left comes first")
    for (i in 10 until 60) queue.add("""{"n":$i,"pad":"${"x".repeat(80)}"}""")
    must(queue.bytes() <= 4000, "The queue never grows past its cap: ${queue.bytes()}")
    must(queue.oldest(100_000).last().startsWith("""{"n":59,"""), "The newest stays when the queue is full")
    queue.add("y".repeat(2000))
    must(queue.oldest(100_000).none { it.startsWith("yyy") }, "An example too large for the queue is dropped")
    fails("An example must be one line") { queue.add("a\nb") }
    queue.clear()
    same(queue.count(), 0, "Clear empties the queue")
    same(queue.bytes(), 0L, "Clear removes the file")
    // Bug hunt 2.1, #28: a batch on its way while the queue is cleared, and newer examples come in. Removing by count took the
    // newer ones, never sent; by content, they stay.
    for (i in 0 until 3) queue.add("""{"n":$i}""")
    val onItsWay = queue.oldest(1000)
    queue.clear()
    for (i in 3 until 6) queue.add("""{"n":$i}""")
    queue.removeSent(onItsWay)
    same(queue.count(), 3, "Examples that weren't sent stay after the queue was cleared mid-upload")
    // The same while a full queue trims its oldest: only what was sent goes.
    queue.clear()
    for (i in 0 until 4) queue.add("""{"n":$i}""")
    val firstTwo = queue.oldest(16)
    same(firstTwo.size, 2, "Two go out")
    queue.removeSent(listOf(firstTwo[1]))
    same(queue.oldest(1000).map { it.substringAfter(':').trimEnd('}') }, listOf("0", "2", "3"), "Only the sent line goes, wherever it is")
    queue.clear()
}

private fun example() {
    val rows = listOf(DoubleArray(18) { it.toDouble() }, DoubleArray(18) { if (it == 2) Double.NaN else 0.5 })
    val example = Example("kept", "hello", floatArrayOf(0.12345f, 0.5f), floatArrayOf(0.25f, 0.75f), floatArrayOf(0f, 16.4f),
        intArrayOf(3, -1), rows, 1, "2.1.0", "abc123", "Titan 2 Elite", "github")
    @Suppress("UNCHECKED_CAST")
    val read = Json.parse(example.line()) as Map<String, Any?>
    same(read.keys, setOf("v", "how", "word", "x", "y", "t", "size", "rows", "kept", "app", "models", "phone", "build"),
        "An example holds only these fields")
    same(read["x"], listOf(0.1235, 0.5), "Positions keep four decimals")
    same(read["t"], listOf(0.0, 16.0), "Times are whole milliseconds")
    same(read["size"], listOf(3.0, -1.0), "Sizes are sensor steps")
    same((read["rows"] as List<*>)[1].let { (it as List<*>)[2] }, null, "NaN numbers become null")
    same(read["kept"], 1.0, "The kept row")
    @Suppress("UNCHECKED_CAST")
    val batch = Json.parse(Example.batch("id-1", listOf(example.line(), example.line()))) as Map<String, Any?>
    same((batch["examples"] as List<*>).size, 2, "A batch holds its examples")
    same(batch["contributor"], "id-1", "A batch holds the contributor ID")
    must(Example.wordAllowed("hello", true), "A dictionary word may be sent")
    must(Example.wordAllowed("don't", true), "An apostrophe is part of a word")
    must(!Example.wordAllowed("hello", false), "A word outside the dictionary is never sent")
    for (word in listOf("", "two words", "a@b.com", "https://x", "1234", "x".repeat(33), "a\nb"))
        must(!Example.wordAllowed(word, true), "Not one word: $word")
    fails("A bad kind must fail") { Example("typed", "a", floatArrayOf(0f), floatArrayOf(0f), floatArrayOf(0f), null, emptyList(), -1, "", "", "", "").line() }
    fails("Rows must have 18 numbers") { Example("kept", "a", floatArrayOf(0f), floatArrayOf(0f), floatArrayOf(0f), null, listOf(DoubleArray(3)), 0, "", "", "", "").line() }
}

/** Sharing's daily totals (#96): days close into the outbox, IDs turn over every 30 days, and nothing but totals goes out. */
private fun dailyCounts() {
    val folder = Files.createTempDirectory("counts").toFile()
    var today = "2026-11-16"
    var made = 0
    fun counts() = DailyCounts(File(folder, "counts.json"), { today }, { "%032x".format(++made) }, { mapOf("app" to "3.0.0", "build" to "play") })
    val first = counts()
    first.add("autocorrect.made")
    first.add("autocorrect.made")
    first.add("swipe.kept.5-7")
    first.add("speed.open.<50")
    // No words, ever: a key that isn't a count's shape is dropped.
    first.add("hello")
    first.add("word.typed.Hello world")
    first.guide(3, "cursor", false)
    first.guide(1, "touchpad", false)
    first.guideSkipped("hunt")
    first.settings(listOf("spelling", "autocorrect"))
    val shown = Json.parse(first.today()) as Map<*, *>
    same(shown["counts"], mapOf("autocorrect.made" to 2.0, "speed.open.<50" to 1.0, "swipe.kept.5-7" to 1.0), "today's totals")
    same(shown["day"], "2026-11-16", "the day, with no time")
    same(shown["guide"], mapOf("furthest" to "cursor", "finished" to false, "skipped" to listOf("hunt")), "the guide's furthest slide")
    same(shown["settings"], mapOf("set" to listOf("autocorrect", "spelling")), "settings by key only")
    same(shown.keys, setOf("v", "envelope", "id", "day", "app", "build", "android", "phone", "models", "counts", "guide", "settings"),
        "the payload holds only its listed fields")
    same(first.due(), emptyList<DailyCounts.Day>(), "today waits until it's over")
    first.save()
    // The next day: yesterday is in the outbox, kept across a restart, with its own ID.
    today = "2026-11-17"
    val second = counts()
    val due = second.due()
    same(due.map { it.day }, listOf("2026-11-16"), "the closed day")
    val sent = Json.parse(due[0].json) as Map<*, *>
    same(sent["id"], due[0].id, "the day's ID")
    same(sent["app"], "3.0.0", "the facts")
    same((sent["counts"] as Map<*, *>)["autocorrect.made"], 2.0, "its totals")
    second.sent(due[0])
    same(second.due(), emptyList<DailyCounts.Day>(), "sent days leave")
    // A day with nothing new sends nothing; the same settings aren't sent twice.
    second.settings(listOf("autocorrect", "spelling"))
    today = "2026-11-18"
    same(second.due(), emptyList<DailyCounts.Day>(), "no news, nothing sent")
    // The ID turns over after 30 days, and the old ones stay for a deletion.
    val firstId = due[0].id
    second.add("crash.count")
    today = "2026-12-20"
    second.add("crash.count")
    today = "2026-12-21"
    val later = second.due()
    must(later.size == 2 && later[0].id == firstId && later[1].id != firstId, "a new ID after 30 days: ${later.map { it.id }}")
    // At most 7 days wait.
    for (day in 1..10) {
        today = "2027-01-%02d".format(day)
        second.add("bar.tap")
    }
    must(second.due().size <= DailyCounts.MAX_DAYS, "at most ${DailyCounts.MAX_DAYS} days wait")
    // Turning off: everything waiting goes, the IDs stay for a deletion; deleting hands them all over.
    second.clear()
    same(second.due(), emptyList<DailyCounts.Day>(), "off deletes what waits")
    same((Json.parse(second.today()) as Map<*, *>)["counts"], emptyMap<String, Any>(), "and today's totals")
    val ids = second.forget()
    must(firstId in ids && ids.size >= 2, "every ID of the year is handed over for deletion: $ids")
    same(second.due(), emptyList<DailyCounts.Day>(), "nothing waits after a deletion")
    folder.deleteRecursively()
}
