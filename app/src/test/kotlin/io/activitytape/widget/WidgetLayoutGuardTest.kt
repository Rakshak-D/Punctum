package io.activitytape.widget

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * RemoteViews can only inflate a fixed whitelist of classes. Anything else turns the whole widget into
 * "Can't load widget" at runtime while compiling and linting happily, so check the layouts statically.
 */
class WidgetLayoutGuardTest {
    private val allowed = setOf(
        "FrameLayout", "LinearLayout", "RelativeLayout", "GridLayout", "AbsoluteLayout",
        "AnalogClock", "Button", "Chronometer", "ImageButton", "ImageView", "ProgressBar", "TextView", "ViewFlipper", "TextClock",
        "AdapterViewFlipper", "GridView", "ListView", "StackView", "CheckBox", "RadioButton", "RadioGroup", "Switch",
    )

    private fun layoutDir(): File = listOf("src/main/res-v2/layout", "app/src/main/res-v2/layout").map(::File).first { it.isDirectory }

    @Test fun widgetLayoutsOnlyUseInflatableClasses() {
        val files = layoutDir().listFiles { f -> f.name.startsWith("widget_") && f.name.endsWith(".xml") }!!
        assertTrue("found widget layouts", files.isNotEmpty())
        for (f in files) {
            val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(f)
            val all = doc.getElementsByTagName("*")
            for (i in 0 until all.length) {
                val tag = all.item(i).nodeName
                assertTrue("${f.name}: <$tag> is not allowed in RemoteViews", tag in allowed)
            }
        }
    }

    @Test fun widgetLayoutsDeclareNoCustomOrThemedAttributesThatBreakLaunchers() {
        for (f in layoutDir().listFiles { f -> f.name.startsWith("widget_") }!!) {
            val text = f.readText()
            assertFalse("${f.name}: ?attr references fail on some launchers' theme contexts", Regex("\"\\?(android:)?attr/(?!progressBarStyleSmall)").containsMatchIn(text))
        }
    }
}
