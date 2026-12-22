package com.blackout.gallery

import com.blackout.gallery.data.Received
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Bug: a photo shared or opened from File Manager did not show in Gallery.
 * Gallery must list itself for shared pictures, and must give a safe name to a copied one.
 */
class ShareInTest {
    private val android = "http://schemas.android.com/apk/res/android"

    private fun filters(): List<Element> {
        val file = listOf(File("src/main/AndroidManifest.xml"), File("app/src/main/AndroidManifest.xml")).first { it.exists() }
        val doc = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder().parse(file)
        val nodes = doc.getElementsByTagName("intent-filter")
        return (0 until nodes.length).map { nodes.item(it) as Element }
    }

    private fun Element.values(tag: String, attr: String): List<String> {
        val nodes = getElementsByTagName(tag)
        return (0 until nodes.length).map { (nodes.item(it) as Element).getAttributeNS(android, attr) }
    }

    @Test
    fun galleryAcceptsSharedPictures() {
        val ok = filters().any { f ->
            "android.intent.action.SEND" in f.values("action", "name") &&
                "android.intent.category.DEFAULT" in f.values("category", "name") &&
                "image/*" in f.values("data", "mimeType")
        }
        assertTrue("Gallery must accept SEND for image/*", ok)
    }

    @Test
    fun keepsAGoodName() {
        assertEquals("IMG_001.jpg", Received.fileName("IMG_001.jpg", "image/jpeg"))
    }

    @Test
    fun dropsAnyFolderFromTheName() {
        assertEquals("a.jpg", Received.fileName("../../etc/a.jpg", "image/jpeg"))
        assertEquals("a.jpg", Received.fileName("C:\\x\\a.jpg", "image/jpeg"))
    }

    @Test
    fun replacesCharactersAndroidRejects() {
        assertFalse(Received.fileName("a:b*c?.png", "image/png").any { it in ":*?" })
    }

    @Test
    fun namesAPictureWithNoNameByItsType() {
        assertEquals("Received.png", Received.fileName(null, "image/png"))
        assertEquals("Received.jpg", Received.fileName("  ", "image/jpeg"))
        assertEquals("Received.jpg", Received.fileName("..", null))
    }
}
