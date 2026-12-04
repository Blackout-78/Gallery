package com.blackout.gallery

import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Bug: Gallery never showed up when another app (like Communications) asked to pick a picture.
 * Android only lists apps whose manifest accepts PICK / GET_CONTENT for pictures.
 */
class PickerTest {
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

    private fun picksPictures(action: String) = filters().any { f ->
        action in f.values("action", "name") &&
            "android.intent.category.DEFAULT" in f.values("category", "name") &&
            "image/*" in f.values("data", "mimeType")
    }

    @Test
    fun listedWhenAnAppAsksToPickAPicture() = assertTrue(picksPictures("android.intent.action.PICK"))

    @Test
    fun listedWhenAnAppAsksForAPictureFile() = assertTrue(picksPictures("android.intent.action.GET_CONTENT"))
}
