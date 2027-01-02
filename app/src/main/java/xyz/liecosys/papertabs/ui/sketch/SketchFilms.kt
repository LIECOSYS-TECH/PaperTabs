// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import android.app.ActivityManager
import android.content.Context
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.core.graphics.ColorUtils
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.data.PhoneMemory
import xyz.liecosys.papertabs.data.sketch.Bounds
import xyz.liecosys.papertabs.data.sketch.SketchItem
import xyz.liecosys.papertabs.data.sketch.SketchPainter
import xyz.liecosys.papertabs.data.sketch.SketchView

private const val LIVE_NANOS = 5_000_000L
private const val STRIP_POINTS = 100_000
private const val BASE_POINTS = 600_000
private const val LEAST_STEPS = 5
private const val LIVE_POINTS = 6_500
private const val NO_ROOM_MS = 1_000L
private const val REST_MS = 90L
private const val BEATS = 40
private const val BETTER = 1.2
private const val STALE = 0.7
private const val SOON_GONE = 0.45
private const val SOON_S = 0.14
internal const val PAINT_STRIPS = 3
internal const val FILM_ROOM = 1.3
internal const val STEP_ROOM = 1.5
internal const val SHARP_ENOUGH = 2.2

internal class SketchFilms(
    context: Context, internal val session: SketchSession, most: Long = picturesRoom(context), internal val liveNanos: Long = LIVE_NANOS
) {
    @Volatile
    internal var limit = most

    internal val painter = SketchPainter(context.applicationContext, BASE_POINTS)
    internal val guides = List(PAINT_STRIPS) { SketchPainter(context.applicationContext, STRIP_POINTS) }
    internal val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    internal val fading = Paint(Paint.FILTER_BITMAP_FLAG)
    internal val adding = Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD) }
    internal val taking = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) }
    internal val place = RectF()
    var shown by mutableStateOf<Shown?>(null)

    var kept by mutableStateOf<List<Kept>>(emptyList())
        private set

    internal var legs by mutableStateOf<List<Leg>>(emptyList())

    @Volatile
    internal var spare: List<Leg> = emptyList()

    internal var travels by mutableStateOf<List<SketchItem>?>(null)
    internal var isResting by mutableStateOf(true)
    internal var beat by mutableLongStateOf(0L)
    internal val wakes = Channel<Unit>(Channel.CONFLATED)
    val isTravelling get() = travels != null
    val keptBytes get() = kept.sumOf { it.film.bytes }

    init {
        session.film = { shown }
    }

    private var countedFor: Pair<List<SketchItem>, Shown>? = null
    private var counted: List<SketchItem> = emptyList()

    fun missing(items: List<SketchItem>, shown: Shown): List<SketchItem> {
        val known = countedFor
        if (known != null && known.first === items && known.second === shown) return counted
        countedFor = items to shown
        counted = if (items === shown.items && shown.lifted.isEmpty()) emptyList() else items.filter { it.id !in shown.drawn }
        return counted
    }

    internal fun lookNow(isDark: Boolean) = Look(session.sketch.board, isDark, session.width.toInt(), session.height.toInt())

    private fun wanted(isDark: Boolean): Want? {
        val view = session.view ?: return null
        if (travels === session.sketch.items) return null
        val width = session.width.toInt()
        val height = session.height.toInt()
        if (width <= 0 || height <= 0) return null
        val want = Want(
            session.sketch.items,
            session.liftedIds,
            session.carried?.ids.orEmpty(),
            session.markerAt,
            session.sketch.board,
            session.revision,
            isDark,
            view,
            width,
            height
        )
        val now = shown ?: return want
        if (
            now.items !== want.items ||
            now.split != want.split ||
            now.lifted != want.lifted ||
            now.isDark != isDark ||
            now.board != want.board ||
            now.width != width ||
            now.height != height
        ) return want
        if (now.base.view == view) return null
        return want.takeIf { !session.isMoving || isResting }
    }

    suspend fun run(isDarkNow: () -> Boolean): Unit = PhoneMemory.whenTight(::giveBack).use { keepFresh(isDarkNow) }

    private suspend fun keepFresh(isDarkNow: () -> Boolean): Unit = coroutineScope {
        launch { snapshotFlow { session.view }.collectLatest { rest() } }
        launch { beats() }
        launch(Dispatchers.Default) { prepare(isDarkNow) }
        while (true) {
            val want = snapshotFlow { wanted(isDarkNow()) }.filterNotNull().first()
            val next = try {
                withContext(Dispatchers.Default) { made(want) }
            } catch (_: OutOfMemoryError) {
                PhoneMemory.giveBack()
                delay(NO_ROOM_MS)
                continue
            }
            if (travels != null && travels === want.items) continue
            shown = next
            withFrameNanos {}
        }
    }

    private suspend fun rest() {
        isResting = false
        delay(REST_MS)
        isResting = true
    }

    private suspend fun beats() {
        for (wake in wakes) {
            var left = BEATS
            do withFrameNanos { beat = it } while (isFading && --left > 0)
        }
    }

    private suspend fun prepare(isDarkNow: () -> Boolean) {
        while (true) {
            val job = snapshotFlow { nextJob(isDarkNow()) }.filterNotNull().first()
            val isDark = isDarkNow()
            val look = lookNow(isDark)
            val items = session.sketch.items
            var lastLook = System.nanoTime()
            val goesOn = {
                val time = System.nanoTime()
                if (session.sketch.items !== items) false
                else if (time - lastLook < 4_000_000) true
                else {
                    lastLook = time
                    nextJob(isDark).let { it != null && (it.view == job.view || (!job.isAll && isStillGood(job))) }
                }
            }
            val hasRoom = PhoneMemory.makeRoom(pictures = job.wide * job.tall * 4L)
            if (!hasRoom && legs.isEmpty() && !job.isAll && job.patches == null) {
                delay(NO_ROOM_MS)
                continue
            }
            val from = System.nanoTime()
            val film = try {
                withContext(Dispatchers.Default) {
                    val bitmap = job.patches?.let {
                        patch(it.film, it.items, items, look.board, isDark, guides[0])
                    } ?: painted(items, look.board, job.view, job.wide, job.tall, isDark, goesOn)
                    bitmap?.let { filmed(it, job.view, job.wide, job.tall) }
                }
            } catch (_: PaintingStopped) {
                withFrameNanos {}
                continue
            }
            if (film == null) {
                kept = kept.filter { it.isAll }
                delay(NO_ROOM_MS)
                continue
            }
            val next = Kept(film, items, look, (System.nanoTime() - from) / 1_000_000, job.isAll)
            kept = roomFor(kept.filter { it !== job.patches && !(job.isAll && it.isAll) } + next, isDark, next)
            withFrameNanos {}
        }
    }

    internal fun giveBack() {
        session.isShort = true
        limit = max(limit / 2, (stepWide * stepTall * 4L) * LEAST_STEPS)
        val held = source?.kept
        val awaited = (legs.firstOrNull { it.to > shareNow } ?: legs.lastOrNull())?.view
        kept = kept.filter { it.isAll || it === held || it.film.view == awaited }
    }

    internal val stepWide get() = (session.width * STEP_ROOM).toInt()
    internal val stepTall get() = (session.height * STEP_ROOM).toInt()
    internal val stepsAtMost get() = (limit / (stepWide * stepTall * 4L).coerceAtLeast(1)).toInt().coerceIn(3, 24) - 2

    fun expect(view: SketchView?) {
        if (view != null) legs = listOf(Leg(view, 0.0, 1.0, true)) else if (travels == null) legs = emptyList()
    }

    internal var trips = 0
    internal var shareNow by mutableDoubleStateOf(0.0)

    internal class Motion(val x: Double, val y: Double, val zoom: Double)

    private val Still = Motion(0.0, 0.0, 0.0)

    @Volatile
    internal var motion = Still

    internal var frameGap = 0L
    private var lastView: SketchView? = null
    private var lastTime = 0L
    internal var source: Source? = null
    internal var before: Source? = null
    internal var fadesFrom = 0L
    private val isFading get() = before != null
    internal val motionNow get() = if (session.isMoving && !isResting) motion else Still

    internal fun speedOf(motion: Motion) = session.view?.let {
        hypot(motion.x, motion.y) * it.scale / session.width.coerceAtLeast(1.0)
    } ?: 0.0

    internal fun follow(view: SketchView, time: Long) {
        val old = lastView
        val gone = (time - lastTime) / 1e9
        frameGap = time - lastTime
        if (old == null || gone > 0.2) motion = Motion(0.0, 0.0, 0.0)
        else if (gone > 0.002) {
            val share = 0.4
            fun mixed(was: Double, now: Double) = was + (now - was) * share
            motion = Motion(
                mixed(motion.x, (view.x - old.x) / gone),
                mixed(motion.y, (view.y - old.y) / gone),
                mixed(motion.zoom, ln(view.scale / old.scale) / gone)
            )
        } else return
        lastView = view
        lastTime = time
    }

    @Volatile
    internal var light: Light? = null

    @Volatile
    internal var liveMost = LIVE_POINTS

    private fun sharpness(it: Film, view: SketchView): Double {
        val ratio = it.view.scale / view.scale
        return if (ratio < 1) ratio else if (ratio < 2.3) 1.0 else 2.3 / ratio
    }

    internal fun covers(it: Kept, view: SketchView): Boolean {
        if (it.isAll) return true
        val used = session.sketch.used ?: return true
        val seen = inside(view.shown(session.width, session.height), used) ?: return true
        return it.film.shown.holds(seen)
    }

    internal fun pick(now: Shown, view: SketchView, isCalm: Boolean): Source {
        val old = source
        val base = baseOf(now)
        if (now.base.view == view && isCalm) return if (old?.kept?.film === now.base) old else Source(base)
        if (isLive(view)) return if (old != null && old.kept == null) old else Source(null)
        val look = base.look
        val films = kept.filter { it.look.isLike(look) } + base
        val soon = SketchView(
            view.x + motion.x * SOON_S,
            view.y + motion.y * SOON_S,
            (view.scale * exp(motion.zoom * SOON_S)).coerceIn(SketchView.FARTHEST, SketchView.CLOSEST)
        )
        fun rank(it: Kept) =
            sharpness(it.film, view) * (if (covers(it, soon)) 1.0 else SOON_GONE) * (if (it.items === now.items) 1.0 else STALE)
        val best = films.filter { covers(it, view) }.maxByOrNull(::rank) ?: session.firstLook?.takeIf { it.look.isDark == look.isDark }
            ?: kept.firstOrNull { it.isAll } ?: base
        val held = old?.kept?.takeIf { it in films && covers(it, view) } ?: return if (old?.kept === best) old else Source(best)
        if (isFading && covers(held, soon)) return old
        return if (held === best || rank(best) < rank(held) * BETTER) old else Source(best)
    }

    private var baseFor: Shown? = null
    private var baseKept: Kept? = null

    private fun baseOf(now: Shown): Kept {
        baseKept?.takeIf { baseFor === now }?.let { return it }
        return Kept(now.base, now.items, Look(now.board, now.isDark, now.width, now.height), now.tookMs, false).also {
            baseFor = now
            baseKept = it
        }
    }

    internal var isOnlyAdded = false
    internal var liveSlow = 0
    internal var staleFor: Pair<List<SketchItem>, List<SketchItem>>? = null
    internal var staleArea: Bounds? = null
    internal var staleItems: List<SketchItem> = emptyList()

    fun sourceNow(): Film? = source?.kept?.film

    fun isLiveNow() = source.let { it != null && it.kept == null }

    fun colorAt(x: Float, y: Float, paper: Int): Int {
        val now = shown ?: return paper
        val view = session.view ?: return paper
        val base = now.base
        val column = floor(base.view.screenX(view.worldX(floor(x) + 0.5, session.width), base.wide.toDouble())).toInt()
        val row = floor(base.view.screenY(view.worldY(floor(y) + 0.5, session.height), base.tall.toDouble())).toInt()
        if (column !in 0 until base.wide || row !in 0 until base.tall) return paper
        return ColorUtils.compositeColors(base.bitmap.getPixel(column, row), paper)
    }
}

internal var usesChip = true

internal fun picturesRoom(context: Context): Long {
    val info = ActivityManager.MemoryInfo()
    context.getSystemService(ActivityManager::class.java)?.getMemoryInfo(info)
    val screen = context.resources.displayMetrics.let { it.widthPixels.toLong() * it.heightPixels * 4 }
    val step = screen * STEP_ROOM * STEP_ROOM
    val most = (info.totalMem / 40).coerceIn(128L * 1024 * 1024, 224L * 1024 * 1024).coerceAtLeast((step * 8).toLong())
    return if (info.totalMem == 0L) most else min(most, max(info.availMem / 5, (step * LEAST_STEPS).toLong()))
}
