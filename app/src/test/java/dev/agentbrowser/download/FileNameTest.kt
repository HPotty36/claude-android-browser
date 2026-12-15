package dev.agentbrowser.download

import org.junit.Assert.assertEquals
import org.junit.Test

class FileNameTest {
    @Test fun theServersNameIsUsed() =
        assertEquals("report.pdf", downloadFileName("attachment; filename=\"report.pdf\"", "https://ex.com/dl?id=3", "application/pdf"))
    @Test fun anUnquotedNameIsUsed() =
        assertEquals("a.zip", downloadFileName("attachment; filename=a.zip", "https://ex.com/dl", null))
    @Test fun anEncodedNameIsDecoded() =
        assertEquals("보고서.pdf", downloadFileName("attachment; filename*=UTF-8''%EB%B3%B4%EA%B3%A0%EC%84%9C.pdf", "https://ex.com/dl", null))
    @Test fun theEncodedNameWinsOverThePlainOne() =
        assertEquals("보고서.pdf", downloadFileName("attachment; filename=\"report.pdf\"; filename*=UTF-8''%EB%B3%B4%EA%B3%A0%EC%84%9C.pdf", "https://ex.com/dl", null))
    @Test fun withoutAHeaderTheAddressNamesTheFile() =
        assertEquals("clip one.mp4", downloadFileName(null, "https://ex.com/files/clip%20one.mp4?tag=12#t", "video/mp4"))
    @Test fun aNameWithoutAnEndingGetsOneFromItsKind() =
        assertEquals("download.mp4", downloadFileName(null, "https://ex.com/", "video/mp4; codecs=avc1"))
    @Test fun anUnknownKindAddsNoEnding() =
        assertEquals("blob", downloadFileName(null, "https://ex.com/blob", "application/octet-stream"))
    @Test fun aNameCannotClimbOutOfTheFolder() =
        assertEquals("passwd", downloadFileName("attachment; filename=\"../../etc/passwd\"", "https://ex.com/dl", null))
    @Test fun charactersAFileNameCannotHoldBecomeSpaces() =
        assertEquals("a b c.txt", downloadFileName("attachment; filename=\"a:b?c.txt\"", "https://ex.com/dl", null))
    @Test fun aPlusSignStaysAPlusSign() =
        assertEquals("c++.zip", downloadFileName(null, "https://ex.com/c++.zip", null))
    @Test fun theKindIsReadWithoutItsCharacterSet() = assertEquals("text/html", bareMimeType("Text/HTML; charset=utf-8"))
}
