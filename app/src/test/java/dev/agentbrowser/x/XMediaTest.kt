package dev.agentbrowser.x

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The answers here are written by hand in the shape X's page gets them, cut down to what is read. They are
 * not recordings: the first run against the real site is on a phone.
 */
class XMediaTest {
    private fun variant(bitrate: Int, size: String) =
        """{"bitrate":$bitrate,"content_type":"video/mp4","url":"https://video.twimg.com/ext_tw_video/9/pu/vid/avc1/$size/v$bitrate.mp4?tag=12"}"""

    private val playlist = """{"content_type":"application/x-mpegURL","url":"https://video.twimg.com/ext_tw_video/9/pu/pl/a.m3u8"}"""

    private fun video(vararg variants: String, type: String = "video", duration: String = "\"duration_millis\":32000,") =
        """{"type":"$type","media_url_https":"https://pbs.twimg.com/thumb.jpg","video_info":{$duration"variants":[${variants.joinToString(",")}]}}"""

    private fun post(id: String, name: String, text: String, media: String?, extra: String = "") = """
        {"__typename":"Tweet","rest_id":"$id",
         "core":{"user_results":{"result":{"core":{"screen_name":"$name"},"legacy":{}}}},
         "legacy":{"id_str":"$id","full_text":"$text"${media?.let { ""","extended_entities":{"media":[$it]}""" }.orEmpty()}}$extra}
    """

    private fun detail(vararg results: String) = """
        {"data":{"threaded_conversation_with_injections_v2":{"instructions":[{"type":"TimelineAddEntries","entries":[
          ${results.joinToString(",") { """{"content":{"itemContent":{"tweet_results":{"result":$it}}}}""" }}
        ]}]}}}
    """

    @Test fun aPostsVideoIsReadBestQualityFirst() {
        val body = detail(post("100", "who", "look at this https://t.co/abc", video(variant(632000, "480x270"), playlist, variant(2176000, "1280x720"), variant(950000, "640x360"))))
        val found = xPostsIn(body).single()
        assertEquals("100", found.id)
        assertEquals("who", found.author)
        assertEquals("look at this", found.text)
        val only = found.videos.single()
        assertEquals(listOf(720, 360, 270), only.variants.map { it.height })
        assertEquals(1280, only.best.width)
        assertEquals(32000L, only.durationMs)
        assertEquals("https://pbs.twimg.com/thumb.jpg", only.thumbnailUrl)
        assertTrue(only.best.url.endsWith("v2176000.mp4?tag=12"))
    }

    @Test fun postsWithoutVideoAreLeftOut() {
        val photo = """{"type":"photo","media_url_https":"https://pbs.twimg.com/a.jpg"}"""
        assertEquals(listOf("2"), xPostsIn(detail(post("1", "a", "words", null), post("2", "b", "clip", video(variant(1, "320x180"))), post("3", "c", "pic", photo))).map { it.id })
    }

    @Test fun aGifIsMarkedAndHasNoLength() {
        val gif = video("""{"bitrate":0,"content_type":"video/mp4","url":"https://video.twimg.com/tweet_video/abc.mp4"}""", type = "animated_gif", duration = "")
        val only = xPostsIn(detail(post("5", "a", "", gif))).single().videos.single()
        assertTrue(only.gif)
        assertNull(only.durationMs)
        assertEquals(0, only.best.height)
        assertEquals("MP4", xQualityLabel(only.best))
    }

    @Test fun aPostWrappedForVisibilityIsRead() {
        val wrapped = """{"__typename":"TweetWithVisibilityResults","tweet":${post("8", "a", "t", video(variant(1, "320x180")))}}"""
        assertEquals("a", xPostsIn(detail(wrapped)).single().author)
    }

    @Test fun aPostThatQuotesAVideoGetsThatVideo() {
        val quoted = post("50", "source", "the clip", video(variant(900, "640x360")))
        val quoting = post("60", "fan", "wow", null, ""","quoted_status_result":{"result":$quoted}""")
        val found = xPostsIn(detail(quoting)).associateBy { it.id }
        assertEquals(setOf("50", "60"), found.keys)
        assertEquals(found.getValue("50").videos, found.getValue("60").videos)
        assertEquals("source", found.getValue("60").author)
    }

    @Test fun aPostWithItsOwnVideoKeepsItWhenItQuotesAnother() {
        val quoted = post("50", "source", "", video(variant(900, "640x360")))
        val quoting = post("60", "fan", "", video(variant(700, "480x270")), ""","quoted_status_result":{"result":$quoted}""")
        assertEquals(270, xPostsIn(detail(quoting)).first { it.id == "60" }.videos.single().best.height)
    }

    @Test fun aRepostCarriesTheOriginalsVideo() {
        val original = post("70", "source", "", video(variant(900, "640x360")))
        val repost = """{"__typename":"Tweet","rest_id":"71","core":{"user_results":{"result":{"legacy":{"screen_name":"fan"}}}},
            "legacy":{"id_str":"71","full_text":"RT","retweeted_status_result":{"result":$original}}}"""
        assertEquals(listOf("70"), xPostsIn(detail(repost)).map { it.id })
    }

    @Test fun anOlderAnswerKeepsTheHandleUnderLegacy() {
        val body = """{"rest_id":"9","core":{"user_results":{"result":{"legacy":{"screen_name":"old"}}}},
            "legacy":{"id_str":"9","full_text":"","extended_entities":{"media":[${video(variant(1, "320x180"))}]}}}"""
        assertEquals("old", xPostsIn(body).single().author)
    }

    @Test fun severalVideosKeepTheirOrder() {
        val media = video(variant(1, "320x180")) + "," + video(variant(1, "1280x720"))
        assertEquals(listOf(180, 720), xPostsIn(detail(post("4", "a", "", media))).single().videos.map { it.best.height })
    }

    @Test fun whatIsNotJsonGivesNothing() = assertEquals(emptyList<XPost>(), xPostsIn("<html>video_info</html>"))

    @Test fun theStoreAnswersForTheAddressOfAPost() {
        val store = XVideos()
        store.take(detail(post("100", "who", "", video(variant(1, "320x180")))))
        assertEquals("100", store.postAt("https://x.com/who/status/100")?.id)
        assertEquals("100", store.postAt("https://x.com/i/status/100/video/1")?.id)
        assertNull(store.postAt("https://x.com/who/status/101"))
        assertNull(store.postAt("https://x.com/home"))
        assertEquals(1, store.version.value)
    }

    @Test fun theStoreForgetsTheOldestPosts() {
        val store = XVideos(limit = 2)
        listOf("1", "2", "3").forEach { store.take(detail(post(it, "a", "", video(variant(1, "320x180"))))) }
        assertNull(store.postAt("https://x.com/a/status/1"))
        assertEquals("3", store.postAt("https://x.com/a/status/3")?.id)
    }

    @Test fun anAnswerWithoutVideosChangesNothing() {
        val store = XVideos()
        store.take(detail(post("1", "a", "words", null)))
        assertEquals(0, store.version.value)
    }

    @Test fun filesAreNamedAfterTheirPost() {
        val one = XPost("100", "who", "", listOf(XVideo(null, null, false, listOf(XVariant("https://v/a.mp4", 1, 0, 0)))))
        assertEquals("who-100.mp4", xFileName(one, 0, 1))
        assertEquals("who-100-2.mp4", xFileName(one, 1, 3))
        assertEquals("x-100.mp4", xFileName(one.copy(author = null), 0, 1))
    }

    @Test fun qualitiesReadByTheirShorterSide() {
        assertEquals("720p", xQualityLabel(XVariant("u", 2176000, 1280, 720)))
        assertEquals("720p", xQualityLabel(XVariant("u", 2176000, 720, 1280)))
        assertEquals("832 kbps", xQualityLabel(XVariant("u", 832000, 0, 0)))
    }

    @Test fun lengthsReadLikeAClock() {
        assertEquals("0:32", clockTime(32_000))
        assertEquals("12:05", clockTime(725_000))
        assertEquals("1:02:05", clockTime(3_725_000))
    }

    private val page = """<html><script>self.push("{\\"variants\\":[
        {\\"url\\":\\"https:\\/\\/video.twimg.com\\/ext_tw_video\\/9\\/pu\\/vid\\/avc1\\/480x270\\/a.mp4?tag=12\\"},
        {\\"url\\":\\"https:\\/\\/video.twimg.com\\/ext_tw_video\\/9\\/pu\\/pl\\/a.m3u8\\"},
        {\\"url\\":\\"https:\\/\\/video.twimg.com\\/ext_tw_video\\/9\\/pu\\/vid\\/avc1\\/1280x720\\/b.mp4?tag=12\\"}]}")
        self.push("https://video.twimg.com/ext_tw_video/10/pu/vid/avc1/320x180/reply.mp4")</script></html>"""

    @Test fun aVideoIsFoundInTextThatIsNotAnAnswer() {
        val found = xVideoInText(page)!!
        assertEquals(listOf(720, 270), found.variants.map { it.height })
        assertEquals("https://video.twimg.com/ext_tw_video/9/pu/vid/avc1/1280x720/b.mp4?tag=12", found.best.url)
    }

    @Test fun textWithoutAVideoGivesNone() = assertNull(xVideoInText("<html>video.twimg.com</html>"))

    @Test fun aGifInTextIsMarked() = assertTrue(xVideoInText("x https://video.twimg.com/tweet_video/abc.mp4 y")!!.gif)

    @Test fun aVideoInAPagesOwnTextGoesToThePostThePageShows() {
        val store = XVideos()
        store.take(page, "https://x.com/who/status/100")
        val post = store.postAt("https://x.com/who/status/100")!!
        assertEquals("who", post.author)
        assertEquals(720, post.videos.single().best.height)
    }

    @Test fun textFromAPageThatShowsNoPostIsLeftAlone() {
        val store = XVideos()
        store.take(page, "https://x.com/home")
        assertEquals(0, store.version.value)
    }

    @Test fun whatIsKnownForCertainIsNotReplacedByAGuess() {
        val store = XVideos()
        store.take(detail(post("100", "who", "", video(variant(1, "640x360")))))
        store.take(page, "https://x.com/who/status/100")
        assertEquals(360, store.postAt("https://x.com/who/status/100")!!.videos.single().best.height)
    }

    @Test fun privateAndNormalPostsAreIsolatedAndClearedSeparately() {
        val store = XVideos()
        store.take(detail(post("10", "pub", "", video(variant(1, "320x180")))), private = false)
        store.take(detail(post("20", "sec", "", video(variant(1, "640x360")))), private = true)
        assertEquals("10", store.postAt("https://x.com/pub/status/10", private = false)?.id)
        assertNull(store.postAt("https://x.com/pub/status/10", private = true))
        assertEquals("20", store.postAt("https://x.com/sec/status/20", private = true)?.id)
        assertNull(store.postAt("https://x.com/sec/status/20", private = false))

        store.clearPrivate()
        assertNull(store.postAt("https://x.com/sec/status/20", private = true))
        assertEquals("10", store.postAt("https://x.com/pub/status/10", private = false)?.id)

        store.clear()
        assertNull(store.postAt("https://x.com/pub/status/10", private = false))
    }

    @Test fun xFileNameStripsPathSeparatorsFromAuthorAndId() {
        val dirty = XPost("../100", "../evil/user", "", listOf(XVideo(null, null, false, listOf(XVariant("https://v/a.mp4", 1, 0, 0)))))
        assertEquals("eviluser-100.mp4", xFileName(dirty, 0, 1))
    }
}
