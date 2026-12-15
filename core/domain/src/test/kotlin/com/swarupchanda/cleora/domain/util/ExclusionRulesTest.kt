package com.swarupchanda.cleora.domain.util

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ExclusionRulesTest {
    @Test
    fun `folders match whole leading segments`() {
        val rules = ExclusionRules(setOf("DCIM/Camera"), emptySet())
        assertTrue(rules.isExcluded("DCIM/Camera/", "a.jpg"))
        assertTrue(rules.isExcluded("DCIM/Camera", "a.jpg"))
        assertTrue(rules.isExcluded("DCIM/Camera/Raw/", "a.dng"))
        assertFalse(rules.isExcluded("DCIM/CameraRoll/", "a.jpg"))
        assertFalse(rules.isExcluded("DCIM/", "a.jpg"))
        assertFalse(rules.isExcluded("Pictures/DCIM/Camera/", "a.jpg"))
    }

    @Test
    fun `partial segment does not match`() {
        val rules = ExclusionRules(setOf("DCIM/Cam"), emptySet())
        assertFalse(rules.isExcluded("DCIM/Camera/", "a.jpg"))
        assertTrue(rules.isExcluded("DCIM/Cam/", "a.jpg"))
    }

    @Test
    fun `folder matching ignores case and stray slashes`() {
        val rules = ExclusionRules(setOf("/whatsapp/Media/ ", "Download\\Telegram\\"), emptySet())
        assertTrue(rules.isExcluded("WhatsApp/Media/WhatsApp Images/", "a.jpg"))
        assertTrue(rules.isExcluded("/WHATSAPP/MEDIA", "a.jpg"))
        assertTrue(rules.isExcluded("Download/Telegram/", "a.pdf"))
        assertFalse(rules.isExcluded("Download/", "a.pdf"))
    }

    @Test
    fun `blank folders never exclude everything`() {
        val rules = ExclusionRules(setOf("", "/", "  "), emptySet())
        assertFalse(rules.isExcluded("DCIM/Camera/", "a.jpg"))
        assertFalse(rules.isExcluded("", "a.jpg"))
    }

    @Test
    fun `extensions match with or without a dot in any case`() {
        val rules = ExclusionRules(emptySet(), setOf(".MP4", "gif", "tar.gz"))
        assertTrue(rules.isExcluded("DCIM/", "clip.mp4"))
        assertTrue(rules.isExcluded("DCIM/", "CLIP.Mp4"))
        assertTrue(rules.isExcluded("Download/", "funny.GIF"))
        assertTrue(rules.isExcluded("Download/", "backup.tar.gz"))
        assertFalse(rules.isExcluded("DCIM/", "clip.mp4.jpg"))
        assertFalse(rules.isExcluded("DCIM/", "mp4"))
        assertFalse(rules.isExcluded("DCIM/", "notmp4"))
        assertFalse(rules.isExcluded("Download/", ".gif"))
    }

    @Test
    fun `none excludes nothing`() {
        assertFalse(ExclusionRules.NONE.isExcluded("DCIM/Camera/", "a.jpg"))
        assertFalse(ExclusionRules.NONE.isExcluded("", ""))
    }
}
