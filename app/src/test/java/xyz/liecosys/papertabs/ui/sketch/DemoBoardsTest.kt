// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import xyz.liecosys.papertabs.data.sketch.SketchFile
import xyz.liecosys.papertabs.data.sketch.SketchShare

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class DemoBoardsTest {
    @Test
    fun theDemoBoardsCanBeSharedAndOpenedAgain() {
        for ((name, board) in listOf("Demo board" to DemoBoards.small(), "Demo board 5000" to DemoBoards.big())) {
            val file = SketchShare.write(board, null)
            val back = SketchShare.read(SketchShare.load(file.inputStream()), null).sketch
            assertEquals(board.items.size, back.items.size)
            assertEquals(listOf("Center", "Far corner"), back.spots.map { it.name })
            board.items.zip(back.items).forEach { (a, b) ->
                assertEquals(a.bounds.left, b.bounds.left, 0.01)
                assertEquals(a.bounds.bottom, b.bounds.bottom, 0.01)
            }
            val points = board.items.sumOf { it.pointCount }
            check(points < SketchFile.MOST_POINTS)
            println(
                "$name: ${board.items.size} lines, $points points, ${file.size / 1024} KB, ${board.used!!.width} x ${board.used!!.height}"
            )
            System.getenv("BOARDS")?.let { folder ->
                val seen = xyz.liecosys.papertabs.data.sketch.SketchView.fitting(board.used!!, 1_000.0, 1_000.0, 10.0)
                val center = board.spots[0].let { xyz.liecosys.papertabs.data.sketch.SketchView(it.x, it.y, 3.0) }
                for ((n, view) in listOf(seen, center).withIndex()) xyz.liecosys.papertabs.data.sketch.SketchPicture.drawn(
                    androidx.test.core.app.ApplicationProvider.getApplicationContext(),
                    board,
                    view,
                    1_000,
                    1_000,
                    false
                )
                    .let { picture ->
                        File(folder, "$name-$n.png").outputStream().use {
                            picture.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                        }
                    }
            }
            System.getenv("BOARDS")?.let { File(it, "$name.ptdraw").writeBytes(file) }
        }
    }
}
