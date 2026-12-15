package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Test

/** 0.4.1 the `filter` field over the `[+ folder]` rows. */
class ClaudeFolderFilterTest {
    private val home = "/h"
    private fun offer(vararg names: String) = claudeFolderOffer(names.toList(), home, emptyList())
    private fun names(l: List<ClaudeFolderChoice>) = l.map { it.name }

    @Test fun emptyOrBlankKeepsAll() {
        val o = offer("beta", "Alpha")
        assertEquals(o, claudeFolderFilter(o, ""))
        assertEquals(o, claudeFolderFilter(o, "   "))
    }

    @Test fun caseInsensitiveContainsWithStartsFirst() {
        val o = offer("my-rootd", "RootD", "rootd-old", "glyph", "xroot")
        assertEquals(listOf("RootD", "rootd-old", "my-rootd"), names(claudeFolderFilter(o, "ROOTD")))
        assertEquals(listOf("RootD", "rootd-old", "my-rootd", "xroot"), names(claudeFolderFilter(o, "root")))
    }

    @Test fun inputIsTrimmed() {
        assertEquals(listOf("glyph"), names(claudeFolderFilter(offer("glyph", "flare"), "  gly \t")))
    }

    @Test fun noMatchIsEmpty() {
        assertEquals(emptyList<String>(), names(claudeFolderFilter(offer("glyph", "flare"), "zzz")))
    }

    @Test fun umlauts() {
        val o = offer("Übung", "grün", "gruen")
        assertEquals(listOf("Übung"), names(claudeFolderFilter(o, "üb")))
        assertEquals(listOf("grün"), names(claudeFolderFilter(o, "GRÜN")))
    }

    @Test fun longNameAndManyNames() {
        val long = "a".repeat(199) + "z"
        assertEquals(listOf(long), names(claudeFolderFilter(offer(long, "b"), "az")))
        val many = offer(*Array(500) { "f%03d".format(it) })
        assertEquals(500, claudeFolderFilter(many, "f").size)
        assertEquals(listOf("f042"), names(claudeFolderFilter(many, "042")))
        assertEquals(
            listOf("f010", "f100", "f101", "f102", "f103", "f104", "f105", "f106", "f107", "f108", "f109", "f110", "f210", "f310", "f410"),
            names(claudeFolderFilter(many, "10")),
        )
    }
}
