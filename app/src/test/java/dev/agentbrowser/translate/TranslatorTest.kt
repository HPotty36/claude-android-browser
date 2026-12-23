package dev.agentbrowser.translate

import dev.agentbrowser.agent.ClaudeError
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TranslatorTest {
    private class FakePage(val items: List<TextItem>) : TranslatablePage {
        val applied = mutableMapOf<Int, String>()
        override suspend fun collect(maxChars: Int): List<TextItem> = items
        override suspend fun apply(items: List<TextItem>) { items.forEach { applied[it.id] = it.text } }
        override suspend fun restore() = applied.clear()
    }

    private class FakeClient(val fail: (List<String>) -> Boolean = { false }) : TranslationClient {
        val calls = mutableListOf<Pair<List<String>, TranslateTarget>>()
        override suspend fun translate(texts: List<String>, target: TranslateTarget): List<String> {
            synchronized(calls) { calls += texts to target }
            if (fail(texts)) throw IllegalStateException("no")
            return texts.map { "<$it>" }
        }
    }

    private fun items(vararg texts: String) = texts.mapIndexed { index, text -> TextItem(index + 1, text) }

    @Test fun piecesAreGroupedUpToTheLimit() {
        val chunks = chunkItems(items("aaaa", "bbbb", "cc", "dddddd"), maxChars = 8)
        assertEquals(listOf(listOf(1, 2), listOf(3, 4)), chunks.map { chunk -> chunk.map { it.id } })
    }

    @Test fun aPieceLongerThanTheLimitGoesAlone() {
        val chunks = chunkItems(items("aa", "x".repeat(50), "bb"), maxChars = 8)
        assertEquals(listOf(listOf(1), listOf(2), listOf(3)), chunks.map { chunk -> chunk.map { it.id } })
    }

    @Test fun noPiecesMeansNoChunks() = assertTrue(chunkItems(emptyList(), maxChars = 8).isEmpty())

    @Test fun aPlainArrayIsRead() = assertEquals(listOf("가", "나"), parseTranslations("""["가","나"]""", expected = 2))
    @Test fun anArrayInsideAFenceOrASentenceIsRead() =
        assertEquals(listOf("가", "나 [1]"), parseTranslations("Here you go:\n```json\n[\"가\", \"나 [1]\"]\n```", expected = 2))
    @Test fun aReplyOfTheWrongLengthIsRejected() = assertNull(parseTranslations("""["가"]""", expected = 2))
    @Test fun aReplyThatIsNotAListOfTextIsRejected() {
        assertNull(parseTranslations("""{"a":"가"}""", expected = 1))
        assertNull(parseTranslations("""[1, 2]""", expected = 2))
        assertNull(parseTranslations("sorry", expected = 1))
    }

    @Test fun everyPieceIsTranslatedAndPutBack() = runBlocking {
        val page = FakePage(items("one", "two", "three"))
        val client = FakeClient()
        val result = Translator(client, maxChunkChars = 6).translate(page, TranslateTarget.KOREAN)
        assertEquals(mapOf(1 to "<one>", 2 to "<two>", 3 to "<three>"), page.applied)
        assertEquals(TranslationResult(translated = 3, total = 3), result)
        assertTrue(client.calls.all { it.second == TranslateTarget.KOREAN })
    }

    @Test fun aChunkThatFailsLeavesItsPiecesAsTheyWere() = runBlocking {
        val page = FakePage(items("one", "two", "three"))
        val result = Translator(FakeClient(fail = { "two" in it }), maxChunkChars = 5).translate(page, TranslateTarget.ENGLISH)
        assertEquals(mapOf(1 to "<one>", 3 to "<three>"), page.applied)
        assertEquals(TranslationResult(translated = 2, total = 3), result)
    }

    @Test fun progressIsReportedAsChunksFinish() = runBlocking {
        val seen = mutableListOf<Pair<Int, Int>>()
        Translator(FakeClient(), maxChunkChars = 5, parallel = 1)
            .translate(FakePage(items("one", "two", "three")), TranslateTarget.KOREAN) { done, total -> seen += done to total }
        assertEquals(listOf(0 to 3, 1 to 3, 2 to 3, 3 to 3), seen)
    }

    @Test fun aPageWithNothingToTranslateAsksNothing() = runBlocking {
        val client = FakeClient()
        val result = Translator(client).translate(FakePage(emptyList()), TranslateTarget.KOREAN)
        assertEquals(TranslationResult(0, 0), result)
        assertTrue(client.calls.isEmpty())
    }

    @Test fun theModelIsToldTheTargetAndGivenOnlyTheTexts() = runBlocking {
        val sent = mutableListOf<Pair<String, String>>()
        val client = ClaudeTranslationClient { system, user ->
            sent += system to user
            """["하나","둘"]"""
        }
        assertEquals(listOf("하나", "둘"), client.translate(listOf("one", "two \"q\""), TranslateTarget.KOREAN))
        assertTrue(sent.single().first.contains("Korean"))
        assertTrue(sent.single().second, sent.single().second.endsWith("""["one","two \"q\""]"""))
        assertTrue(sent.single().second, sent.single().second.contains("Korean"))
    }

    // A model sometimes hands a Japanese headline back as it came. Asked again, plainly, it translates it.
    @Test fun textHandedBackUntranslatedIsAskedForAgain() = runBlocking {
        val sent = mutableListOf<String>()
        val client = ClaudeTranslationClient { _, user ->
            sent += user
            if (sent.size == 1) """["【楽天】前田健太が母校に思い","캡션"]""" else """["【라쿠텐】마에다 겐타, 모교를 생각하다"]"""
        }
        val result = client.translate(listOf("【楽天】前田健太が母校に思い", "キャプション"), TranslateTarget.KOREAN)
        assertEquals(listOf("【라쿠텐】마에다 겐타, 모교를 생각하다", "캡션"), result)
        assertEquals(2, sent.size)
        assertTrue(sent[1], sent[1].endsWith("""["【楽天】前田健太が母校に思い"]"""))
    }

    @Test fun textThatCameBackTranslatedIsNotAskedAgain() = runBlocking {
        var calls = 0
        val client = ClaudeTranslationClient { _, _ -> calls++; """["모교"]""" }
        client.translate(listOf("母校"), TranslateTarget.KOREAN)
        assertEquals(1, calls)
    }

    // Names written in Latin letters stay as they are on a Korean page; that is not a translation left undone.
    @Test fun aNameInLatinLettersMayComeBackAsItIs() = runBlocking {
        var calls = 0
        val client = ClaudeTranslationClient { _, _ -> calls++; """["Yahoo! JAPAN"]""" }
        assertEquals(listOf("Yahoo! JAPAN"), client.translate(listOf("Yahoo! JAPAN"), TranslateTarget.KOREAN))
        assertEquals(1, calls)
    }

    @Test fun textStillUntranslatedWhenAskedAgainIsLeftAsItCame() = runBlocking {
        var calls = 0
        val client = ClaudeTranslationClient { _, _ -> calls++; """["前田健太"]""" }
        assertEquals(listOf("前田健太"), client.translate(listOf("前田健太"), TranslateTarget.KOREAN))
        assertEquals(2, calls)
    }

    @Test fun japaneseHandedBackToAnEnglishReaderIsAskedForAgain() = runBlocking {
        var calls = 0
        val client = ClaudeTranslationClient { _, _ -> calls++; if (calls == 1) """["母校"]""" else """["alma mater"]""" }
        assertEquals(listOf("alma mater"), client.translate(listOf("母校"), TranslateTarget.ENGLISH))
    }

    @Test(expected = UnreadableTranslation::class)
    fun aReplyThatCannotBeUsedIsAnError(): Unit = runBlocking {
        ClaudeTranslationClient { _, _ -> "I cannot do that" }.translate(listOf("one"), TranslateTarget.KOREAN)
    }

    // A sentence cut by bold text or a link goes to the model whole, its pieces marked, and comes back split.
    @Test fun piecesAreMarkedInOrder() = assertEquals("⟦1⟧a⟦2⟧b ⟦3⟧c", joinPieces(listOf("a", "b ", "c")))

    @Test fun theSpacesTheTranslationPutsBetweenPiecesAreKept() = assertEquals(
        listOf("우산을 챙겨 나가시면 ", "안심", "일 것입니다. ", "자세한 내용은 여기", "."),
        splitPieces("⟦1⟧우산을 챙겨 나가시면 ⟦2⟧안심⟦3⟧일 것입니다. ⟦4⟧자세한 내용은 여기⟦5⟧.", count = 5),
    )

    @Test fun aReplyThatLostOrMovedAMarkerIsNotSplit() {
        assertNull(splitPieces("⟦1⟧a⟦3⟧c", count = 3))
        assertNull(splitPieces("⟦2⟧b⟦1⟧a", count = 2))
        assertNull(splitPieces("⟦1⟧a⟦2⟧b⟦2⟧b", count = 2))
        assertNull(splitPieces("a b", count = 2))
    }

    @Test fun piecesNextToEachOtherInOneBlockAreGrouped() {
        val groups = groupByBlock(listOf(TextItem(1, "a", block = 7), TextItem(2, "b", block = 7), TextItem(3, "c", block = 8), TextItem(4, "d", block = 7)))
        assertEquals(listOf(listOf(1, 2), listOf(3), listOf(4)), groups.map { group -> group.map { it.id } })
    }

    private class UpperClient : TranslationClient {
        val calls = mutableListOf<List<String>>()
        var breakMarkers = false
        override suspend fun translate(texts: List<String>, target: TranslateTarget): List<String> {
            calls += texts
            return texts.map { text -> if (breakMarkers && '⟦' in text) text.replace("⟦", "[").uppercase() else text.uppercase() }
        }
    }

    @Test fun aBlockGoesAsOneStringAndComesBackInItsPieces() = runBlocking {
        val page = FakePage(listOf(TextItem(1, "one ", block = 5), TextItem(2, "two", block = 5), TextItem(3, "three", block = 6)))
        val client = UpperClient()
        val result = Translator(client).translate(page, TranslateTarget.KOREAN)
        assertEquals(listOf(listOf("⟦1⟧one ⟦2⟧two", "three")), client.calls)
        assertEquals(mapOf(1 to "ONE ", 2 to "TWO", 3 to "THREE"), page.applied)
        assertEquals(TranslationResult(translated = 3, total = 3), result)
    }

    @Test fun aBlockWhoseMarkersCameBackBrokenIsAskedAgainPieceByPiece() = runBlocking {
        val page = FakePage(listOf(TextItem(1, "one", block = 5), TextItem(2, "two", block = 5)))
        val client = UpperClient().apply { breakMarkers = true }
        val result = Translator(client).translate(page, TranslateTarget.KOREAN)
        assertEquals(listOf(listOf("⟦1⟧one⟦2⟧two"), listOf("one", "two")), client.calls)
        assertEquals(mapOf(1 to "ONE", 2 to "TWO"), page.applied)
        assertEquals(TranslationResult(translated = 2, total = 2), result)
    }

    // Long text never goes out in one request bigger than a chunk: the reply could be cut off at its size limit.
    @Test fun longTextIsCutAtSentenceEnds() {
        assertEquals(listOf("One. ", "Two. ", "Three."), splitLongText("One. Two. Three.", maxChars = 6))
        assertEquals(listOf("一文。", "二文。"), splitLongText("一文。二文。", maxChars = 3))
        assertEquals(listOf("abc", "def", "gh"), splitLongText("abcdefgh", maxChars = 3))
        assertEquals(listOf("short"), splitLongText("short", maxChars = 10))
    }

    @Test fun aParagraphLongerThanAChunkGoesInParts() = runBlocking {
        val (a, b, c) = listOf("a", "b", "c").map { it.repeat(1_000) }
        val page = FakePage(listOf(TextItem(1, a, block = 5), TextItem(2, b, block = 5), TextItem(3, c, block = 5)))
        val client = UpperClient()
        Translator(client, maxChunkChars = 2_500).translate(page, TranslateTarget.KOREAN)
        assertTrue(client.calls.flatten().all { it.length <= 2_500 })
        assertEquals(mapOf(1 to a.uppercase(), 2 to b.uppercase(), 3 to c.uppercase()), page.applied)
    }

    @Test fun aRunLongerThanAChunkIsTranslatedASentenceAtATimeAndPutBackWhole() = runBlocking {
        val page = FakePage(listOf(TextItem(1, "One. Two. Three.")))
        val client = UpperClient()
        val result = Translator(client, maxChunkChars = 6).translate(page, TranslateTarget.KOREAN)
        assertTrue(client.calls.flatten().all { it.length <= 6 })
        assertEquals(mapOf(1 to "ONE. TWO. THREE."), page.applied)
        assertEquals(TranslationResult(translated = 1, total = 1), result)
    }

    private class PickyClient(val reads: (List<String>) -> Boolean, val error: () -> Exception) : TranslationClient {
        val calls = mutableListOf<List<String>>()
        override suspend fun translate(texts: List<String>, target: TranslateTarget): List<String> {
            calls += texts
            if (!reads(texts)) throw error()
            return texts.map { it.uppercase() }
        }
    }

    // A reply cut off by its size limit cannot be read: the request is split in two and each half asked again.
    @Test fun anUnreadableReplyIsAskedForAgainInHalves() = runBlocking {
        val page = FakePage(items("a", "b", "c", "d"))
        val client = PickyClient(reads = { it.size == 1 }, error = { UnreadableTranslation() })
        val result = Translator(client, parallel = 1).translate(page, TranslateTarget.KOREAN)
        assertEquals(mapOf(1 to "A", 2 to "B", 3 to "C", 4 to "D"), page.applied)
        assertEquals(TranslationResult(translated = 4, total = 4), result)
        assertEquals(listOf(4, 2, 1, 1, 2, 1, 1), client.calls.map { it.size })
    }

    // A refused key or a dropped connection fails the same way however small the request: no asking again.
    @Test fun aFailedRequestIsNotAskedForAgain() = runBlocking {
        val page = FakePage(items("a", "b", "c", "d"))
        val client = PickyClient(reads = { false }, error = { IllegalStateException("network") })
        val result = Translator(client).translate(page, TranslateTarget.KOREAN)
        assertEquals(1, client.calls.size)
        assertEquals(TranslationResult(translated = 0, total = 4), result)
    }

    // The API turns requests away for a moment when it is busy, and a phone's connection drops now and then.
    @Test fun aBusyApiIsAskedAgain() = runBlocking {
        var busy = 1
        val client = PickyClient(reads = { busy-- <= 0 }, error = { ClaudeError.Api(529, "Overloaded") })
        val page = FakePage(items("a", "b"))
        val result = Translator(client, retryDelaysMs = listOf(0, 0)).translate(page, TranslateTarget.KOREAN)
        assertEquals(mapOf(1 to "A", 2 to "B"), page.applied)
        assertEquals(TranslationResult(translated = 2, total = 2), result)
        assertEquals(2, client.calls.size)
    }

    @Test fun aDroppedConnectionIsAskedAgain() = runBlocking {
        var dropped = 1
        val client = PickyClient(reads = { dropped-- <= 0 }, error = { ClaudeError.Network() })
        val page = FakePage(items("a"))
        Translator(client, retryDelaysMs = listOf(0, 0)).translate(page, TranslateTarget.KOREAN)
        assertEquals(mapOf(1 to "A"), page.applied)
    }

    @Test fun anApiThatStaysBusyIsAskedTwiceMoreAndThenLeft() = runBlocking {
        val client = PickyClient(reads = { false }, error = { ClaudeError.Api(429, "rate limited") })
        val result = Translator(client, retryDelaysMs = listOf(0, 0)).translate(FakePage(items("a")), TranslateTarget.KOREAN)
        assertEquals(3, client.calls.size)
        assertEquals(TranslationResult(translated = 0, total = 1), result)
    }

    @Test fun aRefusedKeyIsNotAskedAgain() = runBlocking {
        val client = PickyClient(reads = { false }, error = { ClaudeError.Auth() })
        Translator(client, retryDelaysMs = listOf(0, 0)).translate(FakePage(items("a")), TranslateTarget.KOREAN)
        assertEquals(1, client.calls.size)
    }

    // What the user is looking at comes back first, in a small request that is answered quickly.
    @Test fun aSmallerFirstRequestIsCutFromTheLimit() {
        val chunks = chunkItems(items("aa", "bb", "cc", "dd"), maxChars = 6, firstMaxChars = 2)
        assertEquals(listOf(listOf(1), listOf(2, 3, 4)), chunks.map { chunk -> chunk.map { it.id } })
    }

    @Test fun textOnScreenGoesFirst() = runBlocking {
        val page = FakePage(listOf(TextItem(1, "far one"), TextItem(2, "top", onScreen = true), TextItem(3, "far two")))
        val client = FakeClient()
        Translator(client, maxChunkChars = 100, firstChunkChars = 5, parallel = 1).translate(page, TranslateTarget.KOREAN)
        assertEquals(listOf(listOf("top"), listOf("far one", "far two")), client.calls.map { it.first })
    }

    // What the address bar shows once a translation run ends.
    @Test fun aRunThatTranslatedEverythingIsTranslated() =
        assertEquals(TranslationState.Translated, translationOutcome(TranslationState.Off, TranslationResult(3, 3)))
    @Test fun aRunThatMissedSomeSaysHowMany() =
        assertEquals(TranslationState.PartlyTranslated(missed = 2), translationOutcome(TranslationState.Off, TranslationResult(1, 3)))
    @Test fun aRunThatTranslatedNothingFailed() =
        assertEquals(TranslationState.Failed, translationOutcome(TranslationState.Off, TranslationResult(0, 3)))
    @Test fun aPageWithNothingToTranslateStaysAsItWas() =
        assertEquals(TranslationState.Off, translationOutcome(TranslationState.Off, TranslationResult(0, 0)))
    @Test fun tryingAgainWithNothingLeftLeavesThePageTranslated() =
        assertEquals(TranslationState.Translated, translationOutcome(TranslationState.PartlyTranslated(2), TranslationResult(0, 0)))
    @Test fun tryingAgainAndFailingKeepsWhatWasTranslated() = assertEquals(
        TranslationState.PartlyTranslated(missed = 2),
        translationOutcome(TranslationState.PartlyTranslated(2), TranslationResult(0, 2)),
    )

    // A retired translation model is replaced by the chat model rather than failing every page from then on.
    @Test fun theTranslationModelIsUsedUntilTheApiDoesNotKnowIt() = runBlocking {
        val model = TranslationModel("haiku-x") { "sonnet-y" }
        val seen = mutableListOf<String>()
        val reply = model.withFallback {
            seen += model.current()
            if (model.current() == "haiku-x") throw ClaudeError.Api(404, "model: haiku-x") else "ok"
        }
        assertEquals("ok", reply)
        assertEquals(listOf("haiku-x", "sonnet-y"), seen)
        assertEquals("sonnet-y", model.current())
    }

    @Test fun otherErrorsDoNotChangeTheModel() = runBlocking {
        val model = TranslationModel("haiku-x") { "sonnet-y" }
        val failure = runCatching { model.withFallback<String> { throw ClaudeError.Api(500, "overloaded") } }
        assertTrue(failure.isFailure)
        assertEquals("haiku-x", model.current())
    }

    @Test fun parallelChunksAllRetryWhenModelIsRetired() = runBlocking {
        val model = TranslationModel("haiku-x") { "sonnet-y" }
        val gate = CompletableDeferred<Unit>()
        var primaryHits = 0
        val first = async {
            model.withFallback {
                if (model.current() == "haiku-x") {
                    if (++primaryHits == 2) gate.complete(Unit)
                    gate.await()
                    throw ClaudeError.Api(404, "retired")
                }
                "ok-1"
            }
        }
        val second = async {
            model.withFallback {
                if (model.current() == "haiku-x") {
                    if (++primaryHits == 2) gate.complete(Unit)
                    gate.await()
                    throw ClaudeError.Api(404, "retired")
                }
                "ok-2"
            }
        }
        assertEquals(listOf("ok-1", "ok-2"), listOf(first.await(), second.await()))
    }

    @Test fun splitDepthAndBudgetCapHostileUnreadablePages() = runBlocking {
        val page = FakePage(items("a", "b", "c", "d", "e", "f", "g", "h"))
        val depthLimited = PickyClient(reads = { false }, error = { UnreadableTranslation() })
        Translator(depthLimited, parallel = 1, maxSplitDepth = 2).translate(page, TranslateTarget.KOREAN)
        // Depth 0 (8) -> Depth 1 (4, 4) -> Depth 2 (2, 2, 2, 2) = 7 requests max instead of 15.
        assertEquals(7, depthLimited.calls.size)

        val budgetLimited = PickyClient(reads = { false }, error = { UnreadableTranslation() })
        Translator(budgetLimited, parallel = 1, maxSplitDepth = 4, maxRequests = 3).translate(page, TranslateTarget.KOREAN)
        assertEquals(3, budgetLimited.calls.size)
    }

    @Test fun splitPiecesRejectsNonWhitespacePrefixBeforeFirstMarker() {
        assertNull(splitPieces("prefix ⟦1⟧one⟦2⟧two", 2))
        assertEquals(listOf("one", "two"), splitPieces("  ⟦1⟧one⟦2⟧two", 2))
    }

    @Test fun authErrorAbortsRemainingChunksImmediately() = runBlocking {
        val page = FakePage(items("aaaa", "bbbb", "cccc", "dddd"))
        val client = PickyClient(reads = { false }, error = { ClaudeError.Auth() })
        val result = Translator(client, maxChunkChars = 4, firstChunkChars = 4, parallel = 1, retryDelaysMs = emptyList())
            .translate(page, TranslateTarget.KOREAN)
        assertEquals(1, client.calls.size)
        assertEquals(TranslationResult(translated = 0, total = 4), result)
    }

    @Test fun consecutiveNetworkFailuresTripCircuitBreaker() = runBlocking {
        val page = FakePage(items("aaaa", "bbbb", "cccc", "dddd", "eeee"))
        val client = PickyClient(reads = { false }, error = { ClaudeError.Network() })
        Translator(client, maxChunkChars = 4, firstChunkChars = 4, parallel = 1, retryDelaysMs = emptyList())
            .translate(page, TranslateTarget.KOREAN)
        assertEquals(3, client.calls.size)
    }
}
