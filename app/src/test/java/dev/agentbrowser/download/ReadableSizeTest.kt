package dev.agentbrowser.download

import org.junit.Assert.assertEquals
import org.junit.Test

class ReadableSizeTest {
    @Test fun bytes() = assertEquals("512 B", readableSize(512))
    @Test fun kilobytes() = assertEquals("2 KB", readableSize(2_100))
    @Test fun megabytes() = assertEquals("3.5 MB", readableSize(3_670_016))
    @Test fun gigabytes() = assertEquals("1.50 GB", readableSize(1_610_612_736))
}
