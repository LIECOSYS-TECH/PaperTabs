package xyz.liecosys.papertabs.widget

import android.appwidget.AppWidgetHostView
import android.content.Context
import android.os.Parcel
import android.util.SizeF
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.widget.ListView
import android.widget.RemoteViews
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.ExperimentalGlanceApi
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.runComposition
import androidx.test.core.app.ApplicationProvider
import java.lang.reflect.Proxy
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.settings.ThemeMode
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.support.waitUntil

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TiltedWidgetTest {
    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()

    companion object {
        @JvmStatic
        @BeforeClass
        fun keyStore() = FakeAndroidKeyStore.install()
    }

    @Before
    fun start() = waitForVault(app)

    @After
    fun forget() {
        forgetVault()
        forgetDatabase()
        FakeAndroidKeyStore.keys.clear()
    }

    private class NoteWidget(private val note: WidgetView) : GlanceAppWidget() {
        override val sizeMode = SizeMode.Exact

        override suspend fun provideGlance(context: Context, id: GlanceId) =
            provideContent { NoteWidgetContent(note, 0, 1f, ThemeMode.LIGHT, "casual") }
    }

    @OptIn(ExperimentalGlanceApi::class, ExperimentalCoroutinesApi::class)
    private fun drawn(sizes: List<DpSize>): RemoteViews {
        val work = CoroutineScope(Dispatchers.Main).async {
            NoteWidget(WidgetPreviews.note(app)).runComposition(app, sizes = sizes).first()
        }
        waitUntil("widget", runTimers = true) { work.isCompleted }
        return work.getCompleted()
    }

    private fun RemoteViews.sentToTheLauncher(): RemoteViews {
        val parcel = Parcel.obtain()
        writeToParcel(parcel, 0)
        parcel.setDataPosition(0)
        return RemoteViews.CREATOR.createFromParcel(parcel).also { parcel.recycle() }
    }

    private fun RemoteViews.builtInTheBackground(host: AppWidgetHostView, size: SizeF): View {
        val build = RemoteViews::class.java.methods.single {
            it.name == "applyAsync" && it.parameterTypes.getOrNull(5) == SizeF::class.java && it.parameterCount == 6
        }
        val listener = build.parameterTypes[3]
        var built: View? = null
        var failure: Throwable? = null
        val waiting = Proxy.newProxyInstance(listener.classLoader, arrayOf(listener)) { _, call, args ->
            if (call.name == "onViewApplied") built = args[0] as View
            if (call.name == "onError") failure = args[0] as Throwable
            null
        }
        val background = Executors.newSingleThreadExecutor()
        build.invoke(this, app, host, background, waiting, null, size)
        waitUntil("launcher") { built != null || failure != null }
        background.shutdown()
        failure?.let { throw it }
        return checkNotNull(built)
    }

    private fun View.all(): List<View> =
        listOf(this) + if (this is ViewGroup) (0 until childCount).flatMap { getChildAt(it).all() } else emptyList()

    @Test
    fun paperTapeAndLinesAreTiltedTogetherOnTheHomeScreen() {
        val host = AppWidgetHostView(app)
        val widget = drawn(
            listOf(DpSize(180.dp, 200.dp), DpSize(300.dp, 120.dp))
        ).sentToTheLauncher().builtInTheBackground(host, SizeF(180f, 200f))
        host.addView(widget)
        host.measure(MeasureSpec.makeMeasureSpec(360, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(400, MeasureSpec.EXACTLY))
        host.layout(0, 0, 360, 400)

        val tilted = widget.all().single { it.rotation != 0f }
        assertEquals(-1.4f, tilted.rotation, 0f)
        val inside = tilted.all()
        val paper = inside.single { it.id == android.R.id.background }
        assertTrue(paper.clipToOutline)
        assertTrue(paper.left > 0 && paper.top > 0 && paper.right < 360 && paper.bottom < 400)
        assertEquals(3, inside.filterIsInstance<ListView>().single().childCount)
    }
}
