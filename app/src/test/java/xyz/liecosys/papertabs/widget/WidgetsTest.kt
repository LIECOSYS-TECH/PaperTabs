package xyz.liecosys.papertabs.widget

import android.appwidget.AppWidgetHostView
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.compose
import androidx.glance.appwidget.provideContent
import androidx.test.core.app.ApplicationProvider
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.local.NoteDao
import xyz.liecosys.papertabs.data.local.NoteEntity
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.data.repository.NewNote
import xyz.liecosys.papertabs.data.repository.QuickCaptureLineInput
import xyz.liecosys.papertabs.data.repository.getNoteWithLines
import xyz.liecosys.papertabs.data.repository.importNotes
import xyz.liecosys.papertabs.data.repository.moveToTrash
import xyz.liecosys.papertabs.data.repository.permanentlyDelete
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.data.settings.ThemeMode
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.support.waitUntil
import xyz.liecosys.papertabs.ui.theme.PaperFontStyle

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetsTest {
    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()
    private val dao get() = app.database.noteDao()
    private val watching = CoroutineScope(Dispatchers.Default)
    private val plain = { text: String, _: String -> text }

    companion object {
        @JvmStatic
        @BeforeClass
        fun keyStore() = FakeAndroidKeyStore.install()
    }

    @Before
    fun start() = waitForVault(app)

    @After
    fun forget() {
        watching.cancel()
        WidgetTextRenderer.forget()
        AppSettings.setAppLockEnabled(app, false)
        AppSettings.autoSortChecked.set(app, false)
        AppSettings.setStyle(app, PaperFontStyle.COMIC_NEUE)
        forgetVault()
        forgetDatabase()
        FakeAndroidKeyStore.keys.clear()
    }

    private fun add(title: String, vararg lines: String, type: String = NoteLineEntity.TYPE_TEXT): Long = offMain {
        app.repository.importNotes(
            listOf(NewNote(title, lines.map { QuickCaptureLineInput(it, type) })), null
        ).single()
    }

    private fun lines(noteId: Long) = offMain { app.repository.getNoteWithLines(noteId)!!.sortedLines() }

    private fun follow(widgetId: Int): () -> WidgetView? {
        var view: WidgetView? = null
        widgetNoteFlow(app, widgetId).onEach { view = it }.launchIn(watching)
        return { view }
    }

    @Test
    fun aPinnedWidgetNeverShowsAnotherNote() {
        val pinned = add("Diary", "secret")
        add("Doctor questions", "why")
        PaperNoteWidgetPrefs.setSelectedNoteId(app, 5, pinned)
        val view = follow(5)
        waitUntil("the note") { (view() as? WidgetView.Shown)?.item?.note?.title == "Diary" }
        offMain { dao.setLocked(pinned, true) }
        waitUntil("locked") { view() == WidgetView.NoteLocked }
        offMain { dao.setLocked(pinned, false) }
        offMain { app.repository.moveToTrash(pinned) }
        waitUntil("in Trash") { view() == WidgetView.InTrash }
        offMain { app.repository.permanentlyDelete(pinned) }
        waitUntil("gone") { view() == WidgetView.Gone }
        PaperNoteWidgetPrefs.setSelectedNoteId(app, 5, PaperNoteWidgetPrefs.MOST_RECENT_NOTE_ID)
        waitUntil("the latest") { (view() as? WidgetView.Shown)?.item?.note?.title == "Doctor questions" }
        AppSettings.setAppLockEnabled(app, true)
        waitUntil("app lock") { view() == WidgetView.AppLocked }
    }

    @Test
    fun aNoteThatCantBeReadDoesNotStopTheWidget() {
        val id = add("Plan", "x")
        PaperNoteWidgetPrefs.setSelectedNoteId(app, 6, id)
        val broken = { _: String, _: String -> error("vault") }
        assertEquals(WidgetView.Unreadable, offMain { widgetNoteFlow(app, 6, dao, broken).first() })
        val dead = object : NoteDao by dao {
            override fun observeNoteWithLines(noteId: Long) = kotlinx.coroutines.flow.flow<NoteWithLines?> { error("database") }
        }
        assertEquals(WidgetView.Unreadable, offMain { widgetNoteFlow(app, 6, dead, plain).first() })
        assertEquals(WidgetBoard(total = 1), offMain { widgetBoardFlow(app, app.database, broken).first() })
    }

    @Test
    fun theBoardReadsOnlyWhatItShows() {
        offMain {
            repeat(500) { n ->
                val id = dao.insertNote(NoteEntity(title = "t$n", colorHex = "#CBE1F5", sortOrder = n))
                dao.insertLines(
                    List(5) {
                        NoteLineEntity(
                            noteId = id,
                            text = if (it == 0) "" else "l$it",
                            isChecklist = it > 1,
                            isChecked = it == 2,
                            lineOrder = it
                        )
                    }
                )
            }
        }
        var decrypted = 0
        val board = offMain {
            readBoard(loadStoredBoard(dao, WIDGET_MAX_NOTES, byEdit = false)) { text, _ -> text.also { decrypted++ } }
        }
        assertEquals(500, board.total)
        assertEquals(WIDGET_MAX_NOTES * 2, decrypted)
        assertEquals(List(WIDGET_MAX_NOTES) { "t$it" }, board.rows.map { it.note.title })
        assertEquals("l1", board.rows.first().line?.text)
        assertEquals(3 to 1, board.rows.first().boxes?.let { it.total to it.ticked })
    }

    @Test
    fun aTickMovesTheLineOnlyWithAutoSortAndOnlyInAnOpenNote() {
        val id = add("List", "a", "b", "c", type = NoteLineEntity.TYPE_CHECKBOX)
        val first = lines(id).first().id
        assertTrue(offMain { app.repository.setLineChecked(id, first, true) })
        assertEquals(listOf("a", "b", "c"), lines(id).map { it.text })
        assertFalse(offMain { app.repository.setLineChecked(id, first, true) })
        offMain { app.repository.setLineChecked(id, first, false) }
        AppSettings.autoSortChecked.set(app, true)
        offMain { app.repository.setLineChecked(id, first, true) }
        assertEquals(listOf("b", "c", "a"), lines(id).map { it.text })
        offMain { app.repository.setLineChecked(id, first, false) }
        assertEquals(listOf("b", "c", "a"), lines(id).map { it.text })
        offMain { dao.setLocked(id, true) }
        val before = offMain { app.repository.getNoteRow(id)!!.updatedAt }
        Thread.sleep(5)
        assertFalse(offMain { app.repository.setLineChecked(id, first, true) })
        assertEquals(before, offMain { app.repository.getNoteRow(id)!!.updatedAt })
    }

    private fun ink(bitmap: Bitmap): Int {
        val visible = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        Canvas(visible).drawBitmap(bitmap, 0f, 0f, null)
        val pixels = IntArray(visible.width * visible.height)
        visible.getPixels(pixels, 0, visible.width, 0, 0, visible.width, visible.height)
        return pixels.count { android.graphics.Color.alpha(it) > 100 }
    }

    @Test
    fun urduIsDrawnAndLongLinesEndWithDots() {
        val look = TextLook(14f, Color.Black, 300f)
        val urdu = WidgetTextRenderer.draw(app, "\u0633\u0644\u0627\u0645 \u062F\u0646\u06CC\u0627", look)
        assertTrue("${ink(urdu.bitmap)}", ink(urdu.bitmap) > 60)
        assertTrue(urdu.bitmap.width < 300)
        val long = WidgetTextRenderer.draw(app, "word ".repeat(80), look)
        assertTrue(long.shown.endsWith("\u2026"))
        assertTrue(long.shown.length < 100)
    }

    @Test
    fun picturesAreSmallAndForgotten() {
        val look = TextLook(14f, Color.Black, 200f)
        assertEquals(Bitmap.Config.ALPHA_8, WidgetTextRenderer.draw(app, "plain 123 #", look).bitmap.config)
        assertEquals(Bitmap.Config.ARGB_8888, WidgetTextRenderer.draw(app, "milk \uD83E\uDD5B", look).bitmap.config)
        assertTrue(WidgetTextRenderer.cachedBytes > 0)
        val before = WidgetTextRenderer.draw(app, "plain 123 #", look)
        AppSettings.setStyle(app, PaperFontStyle.HANDWRITING)
        assertFalse(before === WidgetTextRenderer.draw(app, "plain 123 #", look))
        AppSettings.setAppLockEnabled(app, true)
        assertEquals(0, WidgetTextRenderer.cachedBytes)
        val budget = PictureBudget(before.bitmap.allocationByteCount)
        assertTrue(budget.takes(before))
        assertFalse(budget.takes(before))
    }

    @Test
    fun readingTheSettingsAgainChangesNothing() {
        AppSettings.autoSortChecked.set(app, true)
        app.getSharedPreferences(xyz.liecosys.papertabs.data.AppStorage.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        AppSettings.init(app)
        assertTrue(AppSettings.autoSortChecked.value)
    }

    private fun show(width: Int, height: Int, content: @Composable () -> Unit): View {
        val widget = object : GlanceAppWidget() {
            override suspend fun provideGlance(context: Context, id: GlanceId) = provideContent(content)
        }
        var views: RemoteViews? = null
        CoroutineScope(Dispatchers.Main).launch { views = widget.compose(app, size = DpSize(width.dp, height.dp)) }
        waitUntil("the widget", runTimers = true) { views != null }
        val density = app.resources.displayMetrics.density
        val frame = AppWidgetHostView(app)
        frame.addView(views!!.apply(app, frame))
        val exact = { dp: Int -> View.MeasureSpec.makeMeasureSpec((dp * density).toInt(), View.MeasureSpec.EXACTLY) }
        repeat(6) {
            frame.all().forEach { it.forceLayout() }
            frame.measure(exact(width), exact(height))
            frame.layout(0, 0, frame.measuredWidth, frame.measuredHeight)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
            Thread.sleep(20)
        }
        return frame
    }

    private fun View.all(): List<View> = listOf(this) +
        ((this as? ViewGroup)?.let { group -> (0 until group.childCount).flatMap { group.getChildAt(it).all() } }.orEmpty())

    @Test
    fun aRowIsOneBoxThatSaysItsText() {
        val frame = show(180, 200) { NoteWidgetContent(WidgetPreviews.note(app), 1, 1f, ThemeMode.LIGHT, "") }
        val boxes = frame.all().filterIsInstance<CheckBox>()
        assertEquals(listOf("Coffee beans", "Fresh fruit", "Bread"), boxes.map { it.text.toString() })
        assertEquals(listOf(true, false, false), boxes.map { it.isChecked })
    }

    @Test
    fun aLineFromTheRightHasItsBoxOnTheRight() {
        val shown = WidgetPreviews.note(app)
        val urdu = "\u062F\u0648\u062F\u06BE"
        val lines = shown.item.lines.mapIndexed { at, line -> if (at == 0) line.copy(text = urdu) else line }
        val view = shown.copy(item = shown.item.copy(note = shown.item.note.copy(title = urdu), lines = lines))
        val frame = show(180, 200) { NoteWidgetContent(view, 1, 1f, ThemeMode.LIGHT, "") }
        fun placeOf(view: View): Int = view.left + ((view.parent as? View)?.let(::placeOf) ?: 0)
        val boxes = frame.all().filterIsInstance<CheckBox>()
        fun textBeside(box: View): View = generateSequence(box.parent as? ViewGroup) { it.parent as? ViewGroup }
            .firstNotNullOf { row -> row.all().filterIsInstance<android.widget.ImageView>().firstOrNull() }
        val texts = boxes.map(::textBeside)
        assertTrue(placeOf(boxes[0]) > placeOf(texts[0]))
        assertTrue(placeOf(boxes[1]) <= placeOf(texts[1]))
    }
}
