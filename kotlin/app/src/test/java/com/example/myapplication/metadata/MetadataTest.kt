package com.example.myapplication.metadata

import java.net.InetAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MetadataTest {
    @Test fun ogTagsWinOverPlainTitle() {
        val m = parseHtmlMetadata(
            """<html><head><title>Plain</title><meta property="og:title" content="OG Title">
               <meta name="description" content="Plain desc"><meta property="og:description" content="OG desc">
               <meta property="og:site_name" content="Example"><meta property="og:image" content="/img/a.png"></head></html>""",
            "https://example.com/post")
        assertEquals("OG Title", m.title); assertEquals("OG desc", m.description); assertEquals("Example", m.publisher)
        assertEquals("https://example.com/img/a.png", m.thumbnailUrl)
    }

    @Test fun fallsBackToTitleAndMetaDescription() {
        val m = parseHtmlMetadata("<title> Hello </title><meta name=\"description\" content=\"d\">", "https://example.com")
        assertEquals("Hello", m.title); assertEquals("d", m.description)
    }

    @Test fun emptyPageIsEmptyAndRejectsNonHttpImage() {
        val m = parseHtmlMetadata("<html><head><meta property=\"og:image\" content=\"javascript:alert(1)\"></head></html>", "https://example.com")
        assertTrue(m.isEmpty); assertNull(m.thumbnailUrl)
    }

    @Test fun blocksNonPublicAddresses() {
        for (a in listOf("127.0.0.1", "10.0.0.5", "192.168.1.1", "172.16.0.1", "169.254.169.254", "0.0.0.0", "::1", "fd00::1", "fe80::1"))
            assertFalse(a, isPublicAddress(InetAddress.getByName(a)))
        assertTrue(isPublicAddress(InetAddress.getByName("8.8.8.8")))
    }
}
