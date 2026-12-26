package com.l0gic0l.materialaudiobook.source

import android.util.Xml
import java.io.StringReader
import org.xmlpull.v1.XmlPullParser

/** An element of an XML document. [name] has its prefix, as in "itunes:author". */
internal class Node(val name: String, val attributes: Map<String, String>) {
    val children = ArrayList<Node>()
    val own = StringBuilder()
    val text: String get() = own.toString().trim()

    fun all(name: String) = children.filter { it.name == name }
    fun first(vararg names: String): Node? = names.firstNotNullOfOrNull { n -> children.firstOrNull { it.name == n } }
    fun words(vararg names: String): String? = names.firstNotNullOfOrNull { n -> children.firstOrNull { it.name == n && it.text.isNotEmpty() }?.text }
    operator fun get(attribute: String): String? = attributes[attribute]
}

/** Reads a document into a tree. Feeds are small enough for that. */
internal fun readXml(text: String): Node = try {
    val parser = Xml.newPullParser().apply {
        setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        setInput(StringReader(text.trimStart('\uFEFF', ' ', '\n', '\r', '\t')))
    }
    val root = Node("", emptyMap())
    val path = ArrayDeque(listOf(root))
    while (true) {
        when (parser.nextToken()) {
            XmlPullParser.END_DOCUMENT -> break
            XmlPullParser.START_TAG -> {
                val node = Node(parser.name, (0 until parser.attributeCount).associate { parser.getAttributeName(it) to parser.getAttributeValue(it) })
                path.last().children += node
                path.addLast(node)
            }
            XmlPullParser.END_TAG -> if (path.size > 1) path.removeLast()
            XmlPullParser.TEXT, XmlPullParser.CDSECT -> path.last().own.append(parser.text)
            // HTML's names for characters are not XML's, but feeds are full of them.
            XmlPullParser.ENTITY_REF -> path.last().own.append(parser.text ?: "&${parser.name};".unescaped())
        }
    }
    root.children.first()
} catch (e: Exception) {
    throw Trouble("That feed could not be read.", e)
}
