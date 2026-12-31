package com.l0gic0l.materialaudiobook.ui

import android.app.Application
import android.content.ComponentName
import android.content.pm.PackageInfo
import android.content.pm.Signature
import android.os.Bundle
import android.os.ParcelFileDescriptor
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.l0gic0l.materialaudiobook.data.Book
import com.l0gic0l.materialaudiobook.data.Progress
import com.l0gic0l.materialaudiobook.data.Spot
import com.l0gic0l.materialaudiobook.data.Track
import com.l0gic0l.materialaudiobook.data.UiPrefs
import com.l0gic0l.materialaudiobook.said.Piece
import com.l0gic0l.materialaudiobook.said.Telling
import com.l0gic0l.materialaudiobook.ui.adaptive.Fold
import com.l0gic0l.tritomite.client.IAnswer
import com.l0gic0l.tritomite.client.ITritomite
import com.l0gic0l.tritomite.client.Jobs
import com.l0gic0l.tritomite.client.Tritomite
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The way to the story so far, with Tritomite and without it. */
@RunWith(RobolectricTestRunner::class)
class StoryScreensTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val model by lazy { AppModel(app) }

    private class Fake(val parts: Array<String>) : ITritomite.Stub() {
        override fun state() = Bundle().apply { putInt(Jobs.VERSION_KEY, 1); putStringArray(Jobs.READY, parts) }
        override fun work(job: String, s: Bundle, input: ParcelFileDescriptor?, output: ParcelFileDescriptor?, answer: IAnswer) = answer.done(Bundle().apply {
            putString(Jobs.TEXT, "Elizabeth Bennet lives with her parents and four sisters at Longbourn. Her mother wants nothing more than to see them all married, and the arrival of the rich and friendly Mr. Bingley at Netherfield gives her hope.\n\nAt the ball Bingley dances with Jane, while his proud friend Darcy refuses to dance with Elizabeth, and she overhears it. Jane falls ill on a visit to Netherfield, and Elizabeth walks there through the mud to look after her.\n\nNow the sisters are home again. Mr. Collins has asked Elizabeth to marry him, and she has said no.")
        })
        override fun stop(answer: IAnswer) = Unit
    }

    private fun install(vararg parts: String) {
        val key = arrayOf(Signature("0a"))
        val pm = shadowOf(app.packageManager)
        @Suppress("DEPRECATION") run { pm.getInternalMutablePackageInfo(app.packageName).signatures = key; pm.installPackage(PackageInfo().apply { packageName = Tritomite.PACKAGE; signatures = key }) }
        shadowOf(app).setComponentNameAndServiceForBindService(ComponentName(Tritomite.PACKAGE, "x"), Fake(arrayOf(*parts)))
        shadowOf(app).setBindServiceCallsOnServiceConnectedDirectly(true)
        runBlocking(Dispatchers.Default) { model.app.voices.look() }
    }

    private val spot = Spot(17, 312_000)
    @Before fun fill() {
        if (!WorkManager.isInitialized()) WorkManager.initialize(app, Configuration.Builder().build())
        model.library.now.books.forEach { model.library.remove(it.id) }
        model.prefs { UiPrefs(dynamicColor = false, reduceMotion = true) }
        model.library.add(Book("pride", "Pride and Prejudice", "Jane Austen", "Karen Savage", "A well-loved story, told in full.", tracks = List(61) { Track("Chapter ${it + 1}", "https://a/$it.mp3", 660.0) }))
        model.library.progress("pride") { Progress(this@StoryScreensTest.spot, 9_000) }
    }
    private fun hear() { for (n in 0..17) "\u201CYour mother will never see you again if you do not marry Mr. Collins, and I will never see you again if you do.\u201D".split(' ').let { w -> model.app.scribe.texts.add("pride", "https://a/$n.mp3", Piece(0, 660_000, w, w.indices.map { 290_000L + it * 400 })) } }
    private fun show(fold: Fold = Fold()) = mutableStateOf<Opening?>(null).let { none -> rule.setContent { Shell(model, none, fold) } }
    private fun shot(name: String) { rule.waitForIdle(); captureScreenRoboImage("src/test/screenshots/$name.png") }
    private fun settle(text: String) = rule.waitUntil(20_000) { rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

    @Test fun `without Tritomite nobody is bothered, and the menu leads to it`() {
        show(); rule.waitForIdle()
        assertEquals(0, rule.onAllNodesWithText("The story so far").fetchSemanticsNodes().size)
        rule.onAllNodesWithText("Pride and Prejudice").onFirst().performClick(); rule.waitForIdle()
        assertEquals(0, rule.onAllNodesWithText("The story so far").fetchSemanticsNodes().size)
        rule.onNodeWithContentDescription("More").performClick()
        rule.onNodeWithText("The story so far").performScrollTo().performClick()
        settle("Get Tritomite"); shot("story_no_tritomite")
    }

    @Test fun `it asks for what is missing`() {
        install(Jobs.PART_TEXT)
        show()
        rule.onNodeWithText("The story so far").performClick()
        settle("Get English, 104 MB")
    }

    @Test fun `back after days`() {
        install(Jobs.PART_TEXT, Jobs.PART_SPEECH)
        show(); shot("story_listen")
        rule.onNodeWithText("The story so far").performClick()
        settle("From the start"); rule.onNodeWithText("Last half hour").assertIsDisplayed(); shot("story_ask")
        rule.runOnIdle { model.app.stories.going.update { it + ("pride" to Telling(writing = true, part = 0.4f)) } }
        settle("Summing it up"); shot("story_coming")
        rule.runOnIdle { model.app.stories.going.update { it - "pride" } }
        hear()
        runBlocking(Dispatchers.Default) { model.app.teller.tell("pride", spot, true) }
        settle("Mr. Bingley at Netherfield"); rule.onNodeWithText("Up to Chapter 18, 5:12").assertIsDisplayed(); shot("story")
        assertEquals("nothing new to tell", 0, rule.onAllNodesWithText("Catch up").fetchSemanticsNodes().size)
        // Going back takes the story away, and going on offers more of it.
        rule.runOnIdle { model.library.progress("pride") { copy(spot = Spot(3, 200_000)) } }
        settle("From the start"); assertEquals(0, rule.onAllNodesWithText("Bingley", substring = true).fetchSemanticsNodes().size)
        rule.runOnIdle { model.library.progress("pride") { copy(spot = Spot(20, 200_000)) } }
        settle("Catch up"); settle("Mr. Bingley at Netherfield")
    }

    @Test fun `who was that`() {
        // It needs no model that writes.
        install(Jobs.PART_SPEECH)
        val w = "It was then that Mr. Collins came to Longbourn with Charlotte Lucas. She had told Jane that Mr. Collins would go to Longbourn again, and Jane laughed.".split(' ')
        model.app.scribe.texts.add("pride", "https://a/3.mp3", Piece(0, 660_000, w, w.indices.map { 290_000L + it * 400 }))
        show()
        rule.onNodeWithText("The story so far").performClick()
        settle("Who was that?")
        rule.onNodeWithText("Mr Collins").performScrollTo().performClick()
        settle("Mr Collins, 2 times"); rule.onNodeWithText("It was then that", substring = true).performScrollTo(); shot("story_who")
        rule.onNodeWithText("Another name, as it sounded").performScrollTo().performTextInput("Wickham")
        rule.onNodeWithContentDescription("Ask").performClick()
        settle("has not come up so far"); shot("story_who_unknown")
        // Whoever goes back to before the first name was said sees none of them.
        rule.runOnIdle { model.library.progress("pride") { copy(spot = Spot(3, 200_000)) } }
        rule.waitUntil(20_000) { rule.onAllNodesWithText("Who was that?").fetchSemanticsNodes().isEmpty() }
    }

    @Config(qualifiers = "w841dp-h701dp-xhdpi")
    @Test fun `the book page unfolded`() {
        install(Jobs.PART_TEXT, Jobs.PART_SPEECH); hear()
        runBlocking(Dispatchers.Default) { model.app.teller.tell("pride", spot, true) }
        show()
        rule.onAllNodesWithText("Pride and Prejudice").onFirst().performClick()
        rule.waitForIdle()
        rule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText("The story so far"))
        settle("Elizabeth Bennet lives"); rule.onAllNodesWithText("Elizabeth Bennet lives", substring = true).onLast().performScrollTo(); shot("story_card_wide")
    }
}
