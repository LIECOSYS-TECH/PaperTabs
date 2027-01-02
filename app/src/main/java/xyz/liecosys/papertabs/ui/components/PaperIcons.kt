// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

const val ICON_STROKE = 1.75f

object PaperIcons {

    private fun lucide(name: String, vararg paths: String): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            for (d in paths) {
                addPath(
                    pathData = PathParser().parsePathString(d).toNodes(),
                    stroke = SolidColor(Color.Black),
                    strokeLineWidth = ICON_STROKE,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round
                )
            }
        }.build()

    val TrashOutline: ImageVector by lazy {
        lucide(
            "TrashOutline",
            "M 10,11 L 10,17",
            "M 14,11 L 14,17",
            "M 19,6 L 19,20 A 2,2 0 0,1 17,22 L 7,22 A 2,2 0 0,1 5,20 L 5,6",
            "M 3,6 L 21,6",
            "M 8,6 L 8,4 A 2,2 0 0,1 10,2 L 14,2 A 2,2 0 0,1 16,4 L 16,6"
        )
    }

    val DragEquals: ImageVector by lazy {
        lucide(
            "DragEquals",
            "M 5,9 L 19,9",
            "M 5,15 L 19,15"
        )
    }

    val Duplicate: ImageVector by lazy {
        lucide(
            "Duplicate",
            "M 4,16 C 2.9,16 2,15.1 2,14 L 2,4 C 2,2.9 2.9,2 4,2 L 14,2 C 15.1,2 16,2.9 16,4",
            "M 10,8 L 20,8 A 2,2 0 0,1 22,10 L 22,20 A 2,2 0 0,1 20,22 L 10,22 A 2,2 0 0,1 8,20 L 8,10 A 2,2 0 0,1 10,8"
        )
    }

    val RestoreArrow: ImageVector by lazy {
        lucide(
            "RestoreArrow",
            "M 3,12 A 9,9 0 1,0 12,3 A 9.75,9.75 0 0,0 5.26,5.74 L 3,8",
            "M 3,3 L 3,8 L 8,8"
        )
    }

    val Bell: ImageVector by lazy {
        lucide(
            "Bell",
            "M 10.268,21 A 2,2 0 0,0 13.732,21",
            "M 3.262,15.326 A 1,1 0 0,0 4,17 L 20,17 A 1,1 0 0,0 20.74,15.327 C 19.41,13.956 18,12.499 18,8 A 6,6 0 0,0 6,8 C 6,12.499 4.589,13.956 3.262,15.326"
        )
    }

    val LockClosed: ImageVector by lazy {
        lucide(
            "LockClosed",
            "M 7,11 L 7,7 A 5,5 0 0,1 17,7 L 17,11",
            "M 5,11 L 19,11 A 2,2 0 0,1 21,13 L 21,20 A 2,2 0 0,1 19,22 L 5,22 A 2,2 0 0,1 3,20 L 3,13 A 2,2 0 0,1 5,11"
        )
    }

    val ExportFile: ImageVector by lazy {
        lucide(
            "ExportFile",
            "M 14,2 L 14,7 A 1,1 0 0,0 15,8 L 20,8",
            "M 4,9.344 L 4,4 A 2,2 0 0,1 6,2 L 14,2 A 2.4,2.4 0 0,1 15.706,2.706 L 19.294,6.294 A 2.4,2.4 0 0,1 20,8 L 20,20 A 2,2 0 0,1 18,22 L 6,22 A 2,2 0 0,1 4.179,20.828",
            "M 7,12 L 4,15",
            "M 7,18 L 4,15 L 12,15"
        )
    }

    val MorphPlus: MorphIconData by lazy {
        MorphIconData(
            name = "Plus",
            strokes = listOf(
                MorphStroke(
                    listOf(
                        Offset(5f, 12f), Offset(19f, 12f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(12f, 5f), Offset(12f, 19f)
                    )
                )
            )
        )
    }

    val MorphBackArrow: MorphIconData by lazy {
        MorphIconData(
            name = "BackArrow",
            strokes = listOf(
                MorphStroke(
                    listOf(
                        Offset(12f, 19f), Offset(5f, 12f), Offset(12f, 5f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(19f, 12f), Offset(5f, 12f)
                    )
                )
            )
        )
    }

    val MorphArrowUp: MorphIconData by lazy {
        MorphIconData(
            name = "ArrowUp",
            strokes = listOf(
                MorphStroke(
                    listOf(
                        Offset(5f, 12f), Offset(12f, 5f), Offset(19f, 12f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(12f, 19f), Offset(12f, 5f)
                    )
                )
            )
        )
    }

    val MorphArrowDown: MorphIconData by lazy {
        MorphIconData(
            name = "ArrowDown",
            strokes = listOf(
                MorphStroke(
                    listOf(
                        Offset(5f, 12f), Offset(12f, 19f), Offset(19f, 12f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(12f, 5f), Offset(12f, 19f)
                    )
                )
            )
        )
    }

    val MorphHeading: MorphIconData by lazy {
        MorphIconData(
            name = "Heading",
            strokes = listOf(
                MorphStroke(listOf(Offset(6f, 5f), Offset(6f, 19f))),
                MorphStroke(listOf(Offset(18f, 5f), Offset(18f, 19f))),
                MorphStroke(listOf(Offset(6f, 12f), Offset(18f, 12f)))
            )
        )
    }

    val MorphMoveIn: MorphIconData by lazy {
        MorphIconData(
            name = "MoveIn",
            strokes = listOf(
                MorphStroke(listOf(Offset(4f, 5f), Offset(4f, 19f))),
                MorphStroke(listOf(Offset(9f, 12f), Offset(20f, 12f))),
                MorphStroke(listOf(Offset(15f, 7f), Offset(20f, 12f), Offset(15f, 17f)))
            )
        )
    }

    val MorphMoveOut: MorphIconData by lazy {
        MorphIconData(
            name = "MoveOut",
            strokes = listOf(
                MorphStroke(listOf(Offset(20f, 5f), Offset(20f, 19f))),
                MorphStroke(listOf(Offset(15f, 12f), Offset(4f, 12f))),
                MorphStroke(listOf(Offset(9f, 7f), Offset(4f, 12f), Offset(9f, 17f)))
            )
        )
    }

    val MorphChecklistOff: MorphIconData by lazy {
        MorphIconData(
            name = "ChecklistOff",
            strokes = listOf(
                MorphStroke(
                    listOf(
                        Offset(8.5f, 3f), Offset(15.5f, 3f), Offset(16.924f, 3.187f), Offset(18.25f, 3.737f),
                        Offset(19.389f, 4.611f), Offset(20.263f, 5.75f), Offset(20.813f, 7.076f), Offset(21f, 8.5f),
                        Offset(21f, 15.5f), Offset(20.813f, 16.924f), Offset(20.263f, 18.25f), Offset(19.389f, 19.389f),
                        Offset(18.25f, 20.263f), Offset(16.924f, 20.813f), Offset(15.5f, 21f), Offset(8.5f, 21f),
                        Offset(7.076f, 20.813f), Offset(5.75f, 20.263f), Offset(4.611f, 19.389f), Offset(3.737f, 18.25f),
                        Offset(3.187f, 16.924f), Offset(3f, 15.5f), Offset(3f, 8.5f), Offset(3.187f, 7.076f),
                        Offset(3.737f, 5.75f), Offset(4.611f, 4.611f), Offset(5.75f, 3.737f), Offset(7.076f, 3.187f),
                        Offset(8.5f, 3f)
                    )
                )
            )
        )
    }

    val MorphChecklistOn: MorphIconData by lazy {
        MorphIconData(
            name = "ChecklistOn",
            strokes = listOf(
                MorphStroke(
                    listOf(
                        Offset(16f, 9f), Offset(10.5f, 14.5f), Offset(8f, 12f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(8.5f, 3f), Offset(15.5f, 3f), Offset(16.924f, 3.187f), Offset(18.25f, 3.737f),
                        Offset(19.389f, 4.611f), Offset(20.263f, 5.75f), Offset(20.813f, 7.076f), Offset(21f, 8.5f),
                        Offset(21f, 15.5f), Offset(20.813f, 16.924f), Offset(20.263f, 18.25f), Offset(19.389f, 19.389f),
                        Offset(18.25f, 20.263f), Offset(16.924f, 20.813f), Offset(15.5f, 21f), Offset(8.5f, 21f),
                        Offset(7.076f, 20.813f), Offset(5.75f, 20.263f), Offset(4.611f, 19.389f), Offset(3.737f, 18.25f),
                        Offset(3.187f, 16.924f), Offset(3f, 15.5f), Offset(3f, 8.5f), Offset(3.187f, 7.076f),
                        Offset(3.737f, 5.75f), Offset(4.611f, 4.611f), Offset(5.75f, 3.737f), Offset(7.076f, 3.187f),
                        Offset(8.5f, 3f)
                    )
                )
            )
        )
    }

    val MorphTrashIdle: MorphIconData by lazy {
        MorphIconData(
            name = "TrashIdle",
            strokes = listOf(
                MorphStroke(
                    listOf(
                        Offset(10f, 11f), Offset(10f, 17f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(14f, 11f), Offset(14f, 17f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(19f, 6f), Offset(19f, 20f), Offset(18.932f, 20.518f), Offset(18.732f, 21f),
                        Offset(18.414f, 21.414f), Offset(18f, 21.732f), Offset(17.518f, 21.932f), Offset(17f, 22f),
                        Offset(7f, 22f), Offset(6.482f, 21.932f), Offset(6f, 21.732f), Offset(5.586f, 21.414f),
                        Offset(5.268f, 21f), Offset(5.068f, 20.518f), Offset(5f, 20f), Offset(5f, 6f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(3f, 6f), Offset(21f, 6f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(8f, 6f), Offset(8f, 4f), Offset(8.068f, 3.482f), Offset(8.268f, 3f),
                        Offset(8.586f, 2.586f), Offset(9f, 2.268f), Offset(9.482f, 2.068f), Offset(10f, 2f),
                        Offset(14f, 2f), Offset(14.518f, 2.068f), Offset(15f, 2.268f), Offset(15.414f, 2.586f),
                        Offset(15.732f, 3f), Offset(15.932f, 3.482f), Offset(16f, 4f), Offset(16f, 6f)
                    )
                )
            )
        )
    }

    val MorphTrashOpen: MorphIconData by lazy {
        MorphIconData(
            name = "TrashOpen",
            strokes = listOf(
                MorphStroke(
                    listOf(
                        Offset(10f, 11f), Offset(10f, 17f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(14f, 11f), Offset(14f, 17f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(19f, 6f), Offset(19f, 20f), Offset(18.932f, 20.518f), Offset(18.732f, 21f),
                        Offset(18.414f, 21.414f), Offset(18f, 21.732f), Offset(17.518f, 21.932f), Offset(17f, 22f),
                        Offset(7f, 22f), Offset(6.482f, 21.932f), Offset(6f, 21.732f), Offset(5.586f, 21.414f),
                        Offset(5.268f, 21f), Offset(5.068f, 20.518f), Offset(5f, 20f), Offset(5f, 6f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(3f, 5.5f), Offset(20.213f, 0.237f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(7.782f, 4.038f), Offset(7.197f, 2.126f), Offset(7.111f, 1.611f), Offset(7.161f, 1.091f),
                        Offset(7.343f, 0.602f), Offset(7.647f, 0.177f), Offset(8.05f, -0.155f), Offset(8.525f, -0.372f),
                        Offset(12.35f, -1.541f), Offset(12.865f, -1.627f), Offset(13.385f, -1.577f), Offset(13.874f, -1.395f),
                        Offset(14.299f, -1.091f), Offset(14.631f, -0.689f), Offset(14.847f, -0.213f), Offset(15.432f, 1.699f)
                    )
                )
            )
        )
    }

    val MorphPinOff: MorphIconData by lazy {
        MorphIconData(
            name = "PinOff",
            strokes = listOf(
                MorphStroke(
                    listOf(
                        Offset(12f, 17f), Offset(12f, 22f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(15f, 9.34f), Offset(15f, 7f), Offset(15.076f, 6.617f), Offset(15.293f, 6.293f),
                        Offset(15.617f, 6.076f), Offset(16f, 6f), Offset(16.518f, 5.932f), Offset(17f, 5.732f),
                        Offset(17.414f, 5.414f), Offset(17.732f, 5f), Offset(17.932f, 4.518f), Offset(18f, 4f),
                        Offset(17.932f, 3.482f), Offset(17.732f, 3f), Offset(17.414f, 2.586f), Offset(17f, 2.268f),
                        Offset(16.518f, 2.068f), Offset(16f, 2f), Offset(7.89f, 2f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(2f, 2f), Offset(22f, 22f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(9f, 9f), Offset(9f, 10.76f), Offset(8.923f, 11.307f), Offset(8.7f, 11.813f),
                        Offset(8.346f, 12.238f), Offset(7.89f, 12.55f), Offset(6.11f, 13.45f), Offset(5.654f, 13.762f),
                        Offset(5.3f, 14.187f), Offset(5.077f, 14.693f), Offset(5f, 15.24f), Offset(5f, 16f),
                        Offset(5.076f, 16.383f), Offset(5.293f, 16.707f), Offset(5.617f, 16.924f), Offset(6f, 17f),
                        Offset(17f, 17f)
                    )
                )
            )
        )
    }

    val MorphPinOn: MorphIconData by lazy {
        MorphIconData(
            name = "PinOn",
            strokes = listOf(
                MorphStroke(
                    listOf(
                        Offset(12f, 17f), Offset(12f, 22f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(9f, 10.76f), Offset(8.923f, 11.307f), Offset(8.7f, 11.813f), Offset(8.346f, 12.238f),
                        Offset(7.89f, 12.55f), Offset(6.11f, 13.45f), Offset(5.654f, 13.762f), Offset(5.3f, 14.187f),
                        Offset(5.077f, 14.693f), Offset(5f, 15.24f), Offset(5f, 16f), Offset(5.076f, 16.383f),
                        Offset(5.293f, 16.707f), Offset(5.617f, 16.924f), Offset(6f, 17f), Offset(18f, 17f),
                        Offset(18.383f, 16.924f), Offset(18.707f, 16.707f), Offset(18.924f, 16.383f), Offset(19f, 16f),
                        Offset(19f, 15.24f), Offset(18.923f, 14.693f), Offset(18.7f, 14.187f), Offset(18.346f, 13.762f),
                        Offset(17.89f, 13.45f), Offset(16.11f, 12.55f), Offset(15.654f, 12.238f), Offset(15.3f, 11.813f),
                        Offset(15.077f, 11.307f), Offset(15f, 10.76f), Offset(15f, 7f), Offset(15.076f, 6.617f),
                        Offset(15.293f, 6.293f), Offset(15.617f, 6.076f), Offset(16f, 6f), Offset(16.518f, 5.932f),
                        Offset(17f, 5.732f), Offset(17.414f, 5.414f), Offset(17.732f, 5f), Offset(17.932f, 4.518f),
                        Offset(18f, 4f), Offset(17.932f, 3.482f), Offset(17.732f, 3f), Offset(17.414f, 2.586f),
                        Offset(17f, 2.268f), Offset(16.518f, 2.068f), Offset(16f, 2f), Offset(8f, 2f),
                        Offset(7.482f, 2.068f), Offset(7f, 2.268f), Offset(6.586f, 2.586f), Offset(6.268f, 3f),
                        Offset(6.068f, 3.482f), Offset(6f, 4f), Offset(6.068f, 4.518f), Offset(6.268f, 5f),
                        Offset(6.586f, 5.414f), Offset(7f, 5.732f), Offset(7.482f, 5.932f), Offset(8f, 6f),
                        Offset(8.383f, 6.076f), Offset(8.707f, 6.293f), Offset(8.924f, 6.617f), Offset(9f, 7f),
                        Offset(9f, 10.76f)
                    )
                )
            )
        )
    }

    val MorphSearch: MorphIconData by lazy {
        MorphIconData(
            name = "Search",
            strokes = listOf(
                MorphStroke(
                    listOf(
                        Offset(21f, 21f), Offset(16.66f, 16.66f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(3f, 11f), Offset(3.068f, 12.044f), Offset(3.273f, 13.071f), Offset(3.609f, 14.061f),
                        Offset(4.072f, 15f), Offset(4.653f, 15.87f), Offset(5.343f, 16.657f), Offset(6.13f, 17.347f),
                        Offset(7f, 17.928f), Offset(7.939f, 18.391f), Offset(8.929f, 18.727f), Offset(9.956f, 18.932f),
                        Offset(11f, 19f), Offset(12.044f, 18.932f), Offset(13.071f, 18.727f), Offset(14.061f, 18.391f),
                        Offset(15f, 17.928f), Offset(15.87f, 17.347f), Offset(16.657f, 16.657f), Offset(17.347f, 15.87f),
                        Offset(17.928f, 15f), Offset(18.391f, 14.061f), Offset(18.727f, 13.071f), Offset(18.932f, 12.044f),
                        Offset(19f, 11f), Offset(18.932f, 9.956f), Offset(18.727f, 8.929f), Offset(18.391f, 7.939f),
                        Offset(17.928f, 7f), Offset(17.347f, 6.13f), Offset(16.657f, 5.343f), Offset(15.87f, 4.653f),
                        Offset(15f, 4.072f), Offset(14.061f, 3.609f), Offset(13.071f, 3.273f), Offset(12.044f, 3.068f),
                        Offset(11f, 3f), Offset(9.956f, 3.068f), Offset(8.929f, 3.273f), Offset(7.939f, 3.609f),
                        Offset(7f, 4.072f), Offset(6.13f, 4.653f), Offset(5.343f, 5.343f), Offset(4.653f, 6.13f),
                        Offset(4.072f, 7f), Offset(3.609f, 7.939f), Offset(3.273f, 8.929f), Offset(3.068f, 9.956f),
                        Offset(3f, 11f)
                    )
                )
            )
        )
    }

    val MorphCloseX: MorphIconData by lazy {
        MorphIconData(
            name = "CloseX",
            strokes = listOf(
                MorphStroke(
                    listOf(
                        Offset(18f, 6f), Offset(6f, 18f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(6f, 6f), Offset(18f, 18f)
                    )
                )
            )
        )
    }

    val MorphCheck: MorphIconData by lazy {
        MorphIconData(
            name = "Check",
            strokes = listOf(
                MorphStroke(
                    listOf(
                        Offset(20f, 6f), Offset(9f, 17f), Offset(4f, 12f)
                    )
                )
            )
        )
    }

    val MorphSelectCircle: MorphIconData by lazy {
        MorphIconData(
            name = "SelectCircle",
            strokes = listOf(
                MorphStroke(
                    listOf(
                        Offset(2f, 12f), Offset(2.086f, 13.305f), Offset(2.341f, 14.588f), Offset(2.761f, 15.827f),
                        Offset(3.34f, 17f), Offset(4.066f, 18.088f), Offset(4.929f, 19.071f), Offset(5.912f, 19.934f),
                        Offset(7f, 20.66f), Offset(8.173f, 21.239f), Offset(9.412f, 21.659f), Offset(10.695f, 21.914f),
                        Offset(12f, 22f), Offset(13.305f, 21.914f), Offset(14.588f, 21.659f), Offset(15.827f, 21.239f),
                        Offset(17f, 20.66f), Offset(18.088f, 19.934f), Offset(19.071f, 19.071f), Offset(19.934f, 18.088f),
                        Offset(20.66f, 17f), Offset(21.239f, 15.827f), Offset(21.659f, 14.588f), Offset(21.914f, 13.305f),
                        Offset(22f, 12f), Offset(21.914f, 10.695f), Offset(21.659f, 9.412f), Offset(21.239f, 8.173f),
                        Offset(20.66f, 7f), Offset(19.934f, 5.912f), Offset(19.071f, 4.929f), Offset(18.088f, 4.066f),
                        Offset(17f, 3.34f), Offset(15.827f, 2.761f), Offset(14.588f, 2.341f), Offset(13.305f, 2.086f),
                        Offset(12f, 2f), Offset(10.695f, 2.086f), Offset(9.412f, 2.341f), Offset(8.173f, 2.761f),
                        Offset(7f, 3.34f), Offset(5.912f, 4.066f), Offset(4.929f, 4.929f), Offset(4.066f, 5.912f),
                        Offset(3.34f, 7f), Offset(2.761f, 8.173f), Offset(2.341f, 9.412f), Offset(2.086f, 10.695f),
                        Offset(2f, 12f)
                    )
                )
                ,
                MorphStroke(
                    listOf(Offset(9f, 12f), Offset(11f, 14f), Offset(15f, 10f))
                )
            )
        )
    }

    val MorphSettingsGear: MorphIconData by lazy {
        MorphIconData(
            name = "SettingsGear",
            strokes = listOf(
                MorphStroke(
                    listOf(
                        Offset(9.671f, 4.136f), Offset(9.781f, 3.617f), Offset(10.004f, 3.136f), Offset(10.33f, 2.718f),
                        Offset(10.742f, 2.384f), Offset(11.219f, 2.152f), Offset(11.735f, 2.032f), Offset(12.266f, 2.032f),
                        Offset(12.782f, 2.152f), Offset(13.259f, 2.384f), Offset(13.671f, 2.718f), Offset(13.997f, 3.136f),
                        Offset(14.22f, 3.617f), Offset(14.33f, 4.136f), Offset(14.426f, 4.624f), Offset(14.624f, 5.081f),
                        Offset(14.914f, 5.486f), Offset(15.282f, 5.821f), Offset(15.714f, 6.07f), Offset(16.188f, 6.222f),
                        Offset(16.683f, 6.27f), Offset(17.178f, 6.212f), Offset(17.649f, 6.051f), Offset(18.152f, 5.888f),
                        Offset(18.68f, 5.843f), Offset(19.204f, 5.917f), Offset(19.698f, 6.106f), Offset(20.136f, 6.402f),
                        Offset(20.497f, 6.79f), Offset(20.762f, 7.248f), Offset(20.917f, 7.754f), Offset(20.954f, 8.282f),
                        Offset(20.872f, 8.804f), Offset(20.674f, 9.295f), Offset(20.372f, 9.729f), Offset(19.979f, 10.084f),
                        Offset(19.604f, 10.412f), Offset(19.307f, 10.811f), Offset(19.102f, 11.264f), Offset(18.996f, 11.751f),
                        Offset(18.996f, 12.248f), Offset(19.102f, 12.735f), Offset(19.307f, 13.188f), Offset(19.604f, 13.587f),
                        Offset(19.979f, 13.915f), Offset(20.372f, 14.27f), Offset(20.674f, 14.704f), Offset(20.872f, 15.195f),
                        Offset(20.954f, 15.717f), Offset(20.917f, 16.245f), Offset(20.762f, 16.751f), Offset(20.497f, 17.209f),
                        Offset(20.136f, 17.597f), Offset(19.698f, 17.893f), Offset(19.204f, 18.082f), Offset(18.68f, 18.156f),
                        Offset(18.152f, 18.111f), Offset(17.649f, 17.948f), Offset(17.178f, 17.787f), Offset(16.683f, 17.729f),
                        Offset(16.188f, 17.777f), Offset(15.714f, 17.929f), Offset(15.282f, 18.178f), Offset(14.914f, 18.513f),
                        Offset(14.624f, 18.918f), Offset(14.426f, 19.375f), Offset(14.33f, 19.863f), Offset(14.22f, 20.382f),
                        Offset(13.997f, 20.863f), Offset(13.671f, 21.281f), Offset(13.259f, 21.615f), Offset(12.782f, 21.847f),
                        Offset(12.266f, 21.967f), Offset(11.735f, 21.967f), Offset(11.219f, 21.847f), Offset(10.742f, 21.615f),
                        Offset(10.33f, 21.281f), Offset(10.004f, 20.863f), Offset(9.781f, 20.382f), Offset(9.671f, 19.863f),
                        Offset(9.575f, 19.374f), Offset(9.377f, 18.917f), Offset(9.087f, 18.512f), Offset(8.718f, 18.178f),
                        Offset(8.287f, 17.929f), Offset(7.813f, 17.777f), Offset(7.317f, 17.729f), Offset(6.822f, 17.787f),
                        Offset(6.351f, 17.948f), Offset(5.848f, 18.111f), Offset(5.32f, 18.156f), Offset(4.796f, 18.082f),
                        Offset(4.302f, 17.893f), Offset(3.864f, 17.597f), Offset(3.503f, 17.209f), Offset(3.238f, 16.751f),
                        Offset(3.083f, 16.245f), Offset(3.046f, 15.717f), Offset(3.128f, 15.195f), Offset(3.326f, 14.704f),
                        Offset(3.628f, 14.27f), Offset(4.021f, 13.915f), Offset(4.396f, 13.587f), Offset(4.693f, 13.188f),
                        Offset(4.898f, 12.735f), Offset(5.004f, 12.248f), Offset(5.004f, 11.751f), Offset(4.898f, 11.264f),
                        Offset(4.693f, 10.811f), Offset(4.396f, 10.412f), Offset(4.021f, 10.084f), Offset(3.629f, 9.729f),
                        Offset(3.327f, 9.295f), Offset(3.129f, 8.805f), Offset(3.047f, 8.282f), Offset(3.085f, 7.755f),
                        Offset(3.24f, 7.249f), Offset(3.504f, 6.791f), Offset(3.865f, 6.404f), Offset(4.303f, 6.108f),
                        Offset(4.796f, 5.918f), Offset(5.32f, 5.844f), Offset(5.847f, 5.889f), Offset(6.35f, 6.051f),
                        Offset(6.821f, 6.212f), Offset(7.316f, 6.27f), Offset(7.811f, 6.222f), Offset(8.285f, 6.07f),
                        Offset(8.717f, 5.821f), Offset(9.085f, 5.486f), Offset(9.375f, 5.081f), Offset(9.573f, 4.624f),
                        Offset(9.669f, 4.136f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(9f, 12f), Offset(9.051f, 12.551f), Offset(9.203f, 13.084f), Offset(9.449f, 13.579f),
                        Offset(9.783f, 14.021f), Offset(10.192f, 14.394f), Offset(10.663f, 14.685f), Offset(11.179f, 14.885f),
                        Offset(11.723f, 14.987f), Offset(12.277f, 14.987f), Offset(12.821f, 14.885f), Offset(13.337f, 14.685f),
                        Offset(13.808f, 14.394f), Offset(14.217f, 14.021f), Offset(14.551f, 13.579f), Offset(14.797f, 13.084f),
                        Offset(14.949f, 12.551f), Offset(15f, 12f), Offset(14.949f, 11.449f), Offset(14.797f, 10.916f),
                        Offset(14.551f, 10.421f), Offset(14.217f, 9.979f), Offset(13.808f, 9.606f), Offset(13.337f, 9.315f),
                        Offset(12.821f, 9.115f), Offset(12.277f, 9.013f), Offset(11.723f, 9.013f), Offset(11.179f, 9.115f),
                        Offset(10.663f, 9.315f), Offset(10.192f, 9.606f), Offset(9.783f, 9.979f), Offset(9.449f, 10.421f),
                        Offset(9.203f, 10.916f), Offset(9.051f, 11.449f), Offset(9f, 12f)
                    )
                )
            )
        )
    }

    val MorphBell: MorphIconData by lazy {
        MorphIconData(
            name = "Bell",
            strokes = listOf(
                MorphStroke(
                    listOf(
                        Offset(10.268f, 21f), Offset(10.586f, 21.414f), Offset(11f, 21.732f), Offset(11.482f, 21.932f),
                        Offset(12f, 22f), Offset(12.518f, 21.932f), Offset(13f, 21.732f), Offset(13.414f, 21.414f),
                        Offset(13.732f, 21f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(3.262f, 15.326f), Offset(3.039f, 15.726f), Offset(3.018f, 16.183f), Offset(3.202f, 16.602f),
                        Offset(3.554f, 16.895f), Offset(4f, 17f), Offset(20f, 17f), Offset(20.446f, 16.895f),
                        Offset(20.798f, 16.603f), Offset(20.983f, 16.184f), Offset(20.962f, 15.727f), Offset(20.74f, 15.327f),
                        Offset(20.473f, 15.051f), Offset(20.207f, 14.767f), Offset(19.944f, 14.47f), Offset(19.687f, 14.156f),
                        Offset(19.439f, 13.818f), Offset(19.201f, 13.451f), Offset(18.977f, 13.051f), Offset(18.77f, 12.612f),
                        Offset(18.581f, 12.128f), Offset(18.415f, 11.594f), Offset(18.273f, 11.006f), Offset(18.157f, 10.358f),
                        Offset(18.072f, 9.644f), Offset(18.018f, 8.86f), Offset(18f, 8f), Offset(17.949f, 7.217f),
                        Offset(17.796f, 6.447f), Offset(17.543f, 5.704f), Offset(17.196f, 5f), Offset(16.76f, 4.347f),
                        Offset(16.243f, 3.757f), Offset(15.653f, 3.24f), Offset(15f, 2.804f), Offset(14.296f, 2.457f),
                        Offset(13.553f, 2.204f), Offset(12.783f, 2.051f), Offset(12f, 2f), Offset(11.217f, 2.051f),
                        Offset(10.447f, 2.204f), Offset(9.704f, 2.457f), Offset(9f, 2.804f), Offset(8.347f, 3.24f),
                        Offset(7.757f, 3.757f), Offset(7.24f, 4.347f), Offset(6.804f, 5f), Offset(6.457f, 5.704f),
                        Offset(6.204f, 6.447f), Offset(6.051f, 7.217f), Offset(6f, 8f), Offset(5.982f, 8.86f),
                        Offset(5.928f, 9.644f), Offset(5.843f, 10.358f), Offset(5.727f, 11.006f), Offset(5.585f, 11.594f),
                        Offset(5.418f, 12.128f), Offset(5.23f, 12.611f), Offset(5.023f, 13.051f), Offset(4.799f, 13.451f),
                        Offset(4.562f, 13.818f), Offset(4.313f, 14.155f), Offset(4.056f, 14.47f), Offset(3.794f, 14.766f),
                        Offset(3.528f, 15.05f), Offset(3.262f, 15.326f)
                    )
                )
            )
        )
    }

    val MorphBellActive: MorphIconData by lazy {
        MorphIconData(
            name = "BellActive",
            strokes = listOf(
                MorphStroke(
                    listOf(
                        Offset(10.268f, 21f), Offset(10.586f, 21.414f), Offset(11f, 21.732f), Offset(11.482f, 21.932f),
                        Offset(12f, 22f), Offset(12.518f, 21.932f), Offset(13f, 21.732f), Offset(13.414f, 21.414f),
                        Offset(13.732f, 21f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(22f, 8f), Offset(21.984f, 7.431f), Offset(21.935f, 6.875f), Offset(21.856f, 6.331f),
                        Offset(21.748f, 5.8f), Offset(21.612f, 5.281f), Offset(21.45f, 4.775f), Offset(21.263f, 4.281f),
                        Offset(21.052f, 3.8f), Offset(20.819f, 3.331f), Offset(20.565f, 2.875f), Offset(20.291f, 2.431f),
                        Offset(20f, 2f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(3.262f, 15.326f), Offset(3.039f, 15.726f), Offset(3.018f, 16.183f), Offset(3.202f, 16.602f),
                        Offset(3.554f, 16.895f), Offset(4f, 17f), Offset(20f, 17f), Offset(20.446f, 16.895f),
                        Offset(20.798f, 16.603f), Offset(20.983f, 16.184f), Offset(20.962f, 15.727f), Offset(20.74f, 15.327f),
                        Offset(20.473f, 15.051f), Offset(20.207f, 14.767f), Offset(19.944f, 14.47f), Offset(19.687f, 14.156f),
                        Offset(19.439f, 13.818f), Offset(19.201f, 13.451f), Offset(18.977f, 13.051f), Offset(18.77f, 12.612f),
                        Offset(18.581f, 12.128f), Offset(18.415f, 11.594f), Offset(18.273f, 11.006f), Offset(18.157f, 10.358f),
                        Offset(18.072f, 9.644f), Offset(18.018f, 8.86f), Offset(18f, 8f), Offset(17.949f, 7.217f),
                        Offset(17.796f, 6.447f), Offset(17.543f, 5.704f), Offset(17.196f, 5f), Offset(16.76f, 4.347f),
                        Offset(16.243f, 3.757f), Offset(15.653f, 3.24f), Offset(15f, 2.804f), Offset(14.296f, 2.457f),
                        Offset(13.553f, 2.204f), Offset(12.783f, 2.051f), Offset(12f, 2f), Offset(11.217f, 2.051f),
                        Offset(10.447f, 2.204f), Offset(9.704f, 2.457f), Offset(9f, 2.804f), Offset(8.347f, 3.24f),
                        Offset(7.757f, 3.757f), Offset(7.24f, 4.347f), Offset(6.804f, 5f), Offset(6.457f, 5.704f),
                        Offset(6.204f, 6.447f), Offset(6.051f, 7.217f), Offset(6f, 8f), Offset(5.982f, 8.86f),
                        Offset(5.928f, 9.644f), Offset(5.843f, 10.358f), Offset(5.727f, 11.006f), Offset(5.585f, 11.594f),
                        Offset(5.418f, 12.128f), Offset(5.23f, 12.611f), Offset(5.023f, 13.051f), Offset(4.799f, 13.451f),
                        Offset(4.562f, 13.818f), Offset(4.313f, 14.155f), Offset(4.056f, 14.47f), Offset(3.794f, 14.766f),
                        Offset(3.528f, 15.05f), Offset(3.262f, 15.326f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(4f, 2f), Offset(3.709f, 2.431f), Offset(3.435f, 2.875f), Offset(3.181f, 3.331f),
                        Offset(2.948f, 3.8f), Offset(2.737f, 4.281f), Offset(2.55f, 4.775f), Offset(2.388f, 5.281f),
                        Offset(2.252f, 5.8f), Offset(2.144f, 6.331f), Offset(2.065f, 6.875f), Offset(2.016f, 7.431f),
                        Offset(2f, 8f)
                    )
                )
            )
        )
    }

    val MorphLockClosed: MorphIconData by lazy {
        MorphIconData(
            name = "LockClosed",
            strokes = listOf(
                MorphStroke(
                    listOf(
                        Offset(7f, 11f), Offset(7f, 7f), Offset(7.043f, 6.347f), Offset(7.17f, 5.706f),
                        Offset(7.381f, 5.087f), Offset(7.67f, 4.5f), Offset(8.033f, 3.956f), Offset(8.464f, 3.464f),
                        Offset(8.956f, 3.033f), Offset(9.5f, 2.67f), Offset(10.087f, 2.381f), Offset(10.706f, 2.17f),
                        Offset(11.347f, 2.043f), Offset(12f, 2f), Offset(12.653f, 2.043f), Offset(13.294f, 2.17f),
                        Offset(13.913f, 2.381f), Offset(14.5f, 2.67f), Offset(15.044f, 3.033f), Offset(15.536f, 3.464f),
                        Offset(15.967f, 3.956f), Offset(16.33f, 4.5f), Offset(16.619f, 5.087f), Offset(16.83f, 5.706f),
                        Offset(16.957f, 6.347f), Offset(17f, 7f), Offset(17f, 11f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(5f, 11f), Offset(19f, 11f), Offset(19.518f, 11.068f), Offset(20f, 11.268f),
                        Offset(20.414f, 11.586f), Offset(20.732f, 12f), Offset(20.932f, 12.482f), Offset(21f, 13f),
                        Offset(21f, 20f), Offset(20.932f, 20.518f), Offset(20.732f, 21f), Offset(20.414f, 21.414f),
                        Offset(20f, 21.732f), Offset(19.518f, 21.932f), Offset(19f, 22f), Offset(5f, 22f),
                        Offset(4.482f, 21.932f), Offset(4f, 21.732f), Offset(3.586f, 21.414f), Offset(3.268f, 21f),
                        Offset(3.068f, 20.518f), Offset(3f, 20f), Offset(3f, 13f), Offset(3.068f, 12.482f),
                        Offset(3.268f, 12f), Offset(3.586f, 11.586f), Offset(4f, 11.268f), Offset(4.482f, 11.068f),
                        Offset(5f, 11f)
                    )
                )
            )
        )
    }

    val MorphLockOpen: MorphIconData by lazy {
        MorphIconData(
            name = "LockOpen",
            strokes = listOf(
                MorphStroke(
                    listOf(
                        Offset(7f, 11f), Offset(7f, 7f), Offset(7.037f, 6.389f), Offset(7.148f, 5.786f),
                        Offset(7.333f, 5.202f), Offset(7.587f, 4.645f), Offset(7.907f, 4.123f), Offset(8.289f, 3.644f),
                        Offset(8.727f, 3.215f), Offset(9.214f, 2.843f), Offset(9.742f, 2.534f), Offset(10.305f, 2.291f),
                        Offset(10.893f, 2.119f), Offset(11.498f, 2.02f), Offset(12.11f, 1.996f), Offset(12.72f, 2.047f),
                        Offset(13.32f, 2.172f), Offset(13.9f, 2.37f), Offset(14.451f, 2.637f), Offset(14.965f, 2.969f),
                        Offset(15.436f, 3.362f), Offset(15.854f, 3.81f), Offset(16.215f, 4.305f), Offset(16.512f, 4.84f),
                        Offset(16.742f, 5.408f), Offset(16.9f, 6f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(5f, 11f), Offset(19f, 11f), Offset(19.518f, 11.068f), Offset(20f, 11.268f),
                        Offset(20.414f, 11.586f), Offset(20.732f, 12f), Offset(20.932f, 12.482f), Offset(21f, 13f),
                        Offset(21f, 20f), Offset(20.932f, 20.518f), Offset(20.732f, 21f), Offset(20.414f, 21.414f),
                        Offset(20f, 21.732f), Offset(19.518f, 21.932f), Offset(19f, 22f), Offset(5f, 22f),
                        Offset(4.482f, 21.932f), Offset(4f, 21.732f), Offset(3.586f, 21.414f), Offset(3.268f, 21f),
                        Offset(3.068f, 20.518f), Offset(3f, 20f), Offset(3f, 13f), Offset(3.068f, 12.482f),
                        Offset(3.268f, 12f), Offset(3.586f, 11.586f), Offset(4f, 11.268f), Offset(4.482f, 11.068f),
                        Offset(5f, 11f)
                    )
                )
            )
        )
    }

    val MorphUndoArrow: MorphIconData by lazy {
        MorphIconData(
            name = "UndoArrow",
            strokes = listOf(
                MorphStroke(
                    listOf(
                        Offset(9f, 14f), Offset(4f, 9f), Offset(9f, 4f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(4f, 9f), Offset(14.5f, 9f), Offset(15.039f, 9.026f), Offset(15.573f, 9.106f),
                        Offset(16.097f, 9.237f), Offset(16.605f, 9.419f), Offset(17.093f, 9.649f), Offset(17.556f, 9.927f),
                        Offset(17.989f, 10.248f), Offset(18.389f, 10.611f), Offset(18.752f, 11.011f), Offset(19.073f, 11.444f),
                        Offset(19.351f, 11.907f), Offset(19.581f, 12.395f), Offset(19.763f, 12.903f), Offset(19.894f, 13.427f),
                        Offset(19.974f, 13.961f), Offset(20f, 14.5f), Offset(19.974f, 15.039f), Offset(19.894f, 15.573f),
                        Offset(19.763f, 16.097f), Offset(19.581f, 16.605f), Offset(19.351f, 17.093f), Offset(19.073f, 17.556f),
                        Offset(18.752f, 17.989f), Offset(18.389f, 18.389f), Offset(17.989f, 18.752f), Offset(17.556f, 19.073f),
                        Offset(17.093f, 19.351f), Offset(16.605f, 19.581f), Offset(16.097f, 19.763f), Offset(15.573f, 19.894f),
                        Offset(15.039f, 19.974f), Offset(14.5f, 20f), Offset(11f, 20f)
                    )
                )
            )
        )
    }

    val MorphRedoArrow: MorphIconData by lazy {
        MorphIconData(
            name = "RedoArrow",
            strokes = listOf(
                MorphStroke(
                    listOf(
                        Offset(15f, 14f), Offset(20f, 9f), Offset(15f, 4f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(20f, 9f), Offset(9.5f, 9f), Offset(8.961f, 9.026f), Offset(8.427f, 9.106f),
                        Offset(7.903f, 9.237f), Offset(7.395f, 9.419f), Offset(6.907f, 9.649f), Offset(6.444f, 9.927f),
                        Offset(6.011f, 10.248f), Offset(5.611f, 10.611f), Offset(5.248f, 11.011f), Offset(4.927f, 11.444f),
                        Offset(4.649f, 11.907f), Offset(4.419f, 12.395f), Offset(4.237f, 12.903f), Offset(4.106f, 13.427f),
                        Offset(4.026f, 13.961f), Offset(4f, 14.5f), Offset(4.026f, 15.039f), Offset(4.106f, 15.573f),
                        Offset(4.237f, 16.097f), Offset(4.419f, 16.605f), Offset(4.649f, 17.093f), Offset(4.927f, 17.556f),
                        Offset(5.248f, 17.989f), Offset(5.611f, 18.389f), Offset(6.011f, 18.752f), Offset(6.444f, 19.073f),
                        Offset(6.907f, 19.351f), Offset(7.395f, 19.581f), Offset(7.903f, 19.763f), Offset(8.427f, 19.894f),
                        Offset(8.961f, 19.974f), Offset(9.5f, 20f), Offset(13f, 20f)
                    )
                )
            )
        )
    }

    val MorphExportFile: MorphIconData by lazy {
        MorphIconData(
            name = "ExportFile",
            strokes = listOf(
                MorphStroke(
                    listOf(
                        Offset(14f, 2f), Offset(14f, 7f), Offset(14.076f, 7.383f), Offset(14.293f, 7.707f),
                        Offset(14.617f, 7.924f), Offset(15f, 8f), Offset(20f, 8f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(4f, 9.344f), Offset(4f, 4f), Offset(4.068f, 3.482f), Offset(4.268f, 3f),
                        Offset(4.586f, 2.586f), Offset(5f, 2.268f), Offset(5.482f, 2.068f), Offset(6f, 2f),
                        Offset(14f, 2f), Offset(14.471f, 2.045f), Offset(14.924f, 2.182f), Offset(15.341f, 2.405f),
                        Offset(15.706f, 2.706f), Offset(19.294f, 6.294f), Offset(19.595f, 6.659f), Offset(19.818f, 7.076f),
                        Offset(19.955f, 7.529f), Offset(20f, 8f), Offset(20f, 20f), Offset(19.932f, 20.518f),
                        Offset(19.732f, 21f), Offset(19.414f, 21.414f), Offset(19f, 21.732f), Offset(18.518f, 21.932f),
                        Offset(18f, 22f), Offset(6f, 22f), Offset(5.546f, 21.948f), Offset(5.116f, 21.794f),
                        Offset(4.732f, 21.547f), Offset(4.414f, 21.219f), Offset(4.179f, 20.828f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(7f, 12f), Offset(4f, 15f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(7f, 18f), Offset(4f, 15f), Offset(12f, 15f)
                    )
                )
            )
        )
    }

    val MorphDuplicate: MorphIconData by lazy {
        MorphIconData(
            name = "Duplicate",
            strokes = listOf(
                MorphStroke(
                    listOf(
                        Offset(4f, 16f), Offset(3.47f, 15.928f), Offset(2.993f, 15.726f), Offset(2.588f, 15.413f),
                        Offset(2.274f, 15.007f), Offset(2.072f, 14.53f), Offset(2f, 14f), Offset(2f, 4f),
                        Offset(2.072f, 3.47f), Offset(2.274f, 2.993f), Offset(2.588f, 2.588f), Offset(2.993f, 2.274f),
                        Offset(3.47f, 2.072f), Offset(4f, 2f), Offset(14f, 2f), Offset(14.53f, 2.072f),
                        Offset(15.007f, 2.274f), Offset(15.413f, 2.588f), Offset(15.726f, 2.993f), Offset(15.928f, 3.47f),
                        Offset(16f, 4f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(10f, 8f), Offset(20f, 8f), Offset(20.518f, 8.068f), Offset(21f, 8.268f),
                        Offset(21.414f, 8.586f), Offset(21.732f, 9f), Offset(21.932f, 9.482f), Offset(22f, 10f),
                        Offset(22f, 20f), Offset(21.932f, 20.518f), Offset(21.732f, 21f), Offset(21.414f, 21.414f),
                        Offset(21f, 21.732f), Offset(20.518f, 21.932f), Offset(20f, 22f), Offset(10f, 22f),
                        Offset(9.482f, 21.932f), Offset(9f, 21.732f), Offset(8.586f, 21.414f), Offset(8.268f, 21f),
                        Offset(8.068f, 20.518f), Offset(8f, 20f), Offset(8f, 10f), Offset(8.068f, 9.482f),
                        Offset(8.268f, 9f), Offset(8.586f, 8.586f), Offset(9f, 8.268f), Offset(9.482f, 8.068f),
                        Offset(10f, 8f)
                    )
                )
            )
        )
    }

    val MorphShare: MorphIconData by lazy {
        MorphIconData(
            name = "Share",
            strokes = listOf(
                MorphStroke(
                    listOf(
                        Offset(8.59f, 13.51f), Offset(15.42f, 17.49f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(15.41f, 6.51f), Offset(8.59f, 10.49f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(15f, 5f), Offset(15.051f, 5.551f), Offset(15.203f, 6.084f), Offset(15.449f, 6.579f),
                        Offset(15.783f, 7.021f), Offset(16.192f, 7.394f), Offset(16.663f, 7.685f), Offset(17.179f, 7.885f),
                        Offset(17.723f, 7.987f), Offset(18.277f, 7.987f), Offset(18.821f, 7.885f), Offset(19.337f, 7.685f),
                        Offset(19.808f, 7.394f), Offset(20.217f, 7.021f), Offset(20.551f, 6.579f), Offset(20.797f, 6.084f),
                        Offset(20.949f, 5.551f), Offset(21f, 5f), Offset(20.949f, 4.449f), Offset(20.797f, 3.916f),
                        Offset(20.551f, 3.421f), Offset(20.217f, 2.979f), Offset(19.808f, 2.606f), Offset(19.337f, 2.315f),
                        Offset(18.821f, 2.115f), Offset(18.277f, 2.013f), Offset(17.723f, 2.013f), Offset(17.179f, 2.115f),
                        Offset(16.663f, 2.315f), Offset(16.192f, 2.606f), Offset(15.783f, 2.979f), Offset(15.449f, 3.421f),
                        Offset(15.203f, 3.916f), Offset(15.051f, 4.449f), Offset(15f, 5f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(3f, 12f), Offset(3.051f, 12.551f), Offset(3.203f, 13.084f), Offset(3.449f, 13.579f),
                        Offset(3.783f, 14.021f), Offset(4.192f, 14.394f), Offset(4.663f, 14.685f), Offset(5.179f, 14.885f),
                        Offset(5.723f, 14.987f), Offset(6.277f, 14.987f), Offset(6.821f, 14.885f), Offset(7.337f, 14.685f),
                        Offset(7.808f, 14.394f), Offset(8.217f, 14.021f), Offset(8.551f, 13.579f), Offset(8.797f, 13.084f),
                        Offset(8.949f, 12.551f), Offset(9f, 12f), Offset(8.949f, 11.449f), Offset(8.797f, 10.916f),
                        Offset(8.551f, 10.421f), Offset(8.217f, 9.979f), Offset(7.808f, 9.606f), Offset(7.337f, 9.315f),
                        Offset(6.821f, 9.115f), Offset(6.277f, 9.013f), Offset(5.723f, 9.013f), Offset(5.179f, 9.115f),
                        Offset(4.663f, 9.315f), Offset(4.192f, 9.606f), Offset(3.783f, 9.979f), Offset(3.449f, 10.421f),
                        Offset(3.203f, 10.916f), Offset(3.051f, 11.449f), Offset(3f, 12f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(15f, 19f), Offset(15.051f, 19.551f), Offset(15.203f, 20.084f), Offset(15.449f, 20.579f),
                        Offset(15.783f, 21.021f), Offset(16.192f, 21.394f), Offset(16.663f, 21.685f), Offset(17.179f, 21.885f),
                        Offset(17.723f, 21.987f), Offset(18.277f, 21.987f), Offset(18.821f, 21.885f), Offset(19.337f, 21.685f),
                        Offset(19.808f, 21.394f), Offset(20.217f, 21.021f), Offset(20.551f, 20.579f), Offset(20.797f, 20.084f),
                        Offset(20.949f, 19.551f), Offset(21f, 19f), Offset(20.949f, 18.449f), Offset(20.797f, 17.916f),
                        Offset(20.551f, 17.421f), Offset(20.217f, 16.979f), Offset(19.808f, 16.606f), Offset(19.337f, 16.315f),
                        Offset(18.821f, 16.115f), Offset(18.277f, 16.013f), Offset(17.723f, 16.013f), Offset(17.179f, 16.115f),
                        Offset(16.663f, 16.315f), Offset(16.192f, 16.606f), Offset(15.783f, 16.979f), Offset(15.449f, 17.421f),
                        Offset(15.203f, 17.916f), Offset(15.051f, 18.449f), Offset(15f, 19f)
                    )
                )
            )
        )
    }

    val MorphBackupShield: MorphIconData by lazy {
        MorphIconData(
            name = "BackupShield",
            strokes = listOf(
                MorphStroke(
                    listOf(
                        Offset(20f, 13f), Offset(19.98f, 13.638f), Offset(19.922f, 14.249f), Offset(19.828f, 14.832f),
                        Offset(19.697f, 15.389f), Offset(19.533f, 15.921f), Offset(19.336f, 16.428f), Offset(19.107f, 16.911f),
                        Offset(18.849f, 17.371f), Offset(18.562f, 17.808f), Offset(18.249f, 18.223f), Offset(17.909f, 18.617f),
                        Offset(17.545f, 18.99f), Offset(17.158f, 19.344f), Offset(16.75f, 19.679f), Offset(16.322f, 19.995f),
                        Offset(15.875f, 20.293f), Offset(15.41f, 20.575f), Offset(14.93f, 20.841f), Offset(14.436f, 21.091f),
                        Offset(13.928f, 21.326f), Offset(13.408f, 21.547f), Offset(12.879f, 21.755f), Offset(12.34f, 21.95f),
                        Offset(12.174f, 21.991f), Offset(12.004f, 22.003f), Offset(11.834f, 21.986f), Offset(11.67f, 21.94f),
                        Offset(11.13f, 21.746f), Offset(10.599f, 21.539f), Offset(10.079f, 21.319f), Offset(9.57f, 21.085f),
                        Offset(9.074f, 20.836f), Offset(8.594f, 20.571f), Offset(8.129f, 20.29f), Offset(7.681f, 19.992f),
                        Offset(7.252f, 19.676f), Offset(6.843f, 19.342f), Offset(6.456f, 18.989f), Offset(6.092f, 18.616f),
                        Offset(5.752f, 18.222f), Offset(5.438f, 17.807f), Offset(5.151f, 17.371f), Offset(4.893f, 16.911f),
                        Offset(4.664f, 16.428f), Offset(4.467f, 15.921f), Offset(4.303f, 15.389f), Offset(4.172f, 14.832f),
                        Offset(4.078f, 14.249f), Offset(4.02f, 13.638f), Offset(4f, 13f), Offset(4f, 6f),
                        Offset(4.076f, 5.617f), Offset(4.293f, 5.293f), Offset(4.617f, 5.076f), Offset(5f, 5f),
                        Offset(5.47f, 4.979f), Offset(5.954f, 4.918f), Offset(6.449f, 4.819f), Offset(6.951f, 4.685f),
                        Offset(7.458f, 4.518f), Offset(7.965f, 4.32f), Offset(8.469f, 4.094f), Offset(8.967f, 3.842f),
                        Offset(9.455f, 3.567f), Offset(9.929f, 3.27f), Offset(10.388f, 2.956f), Offset(10.826f, 2.625f),
                        Offset(11.24f, 2.28f), Offset(11.595f, 2.072f), Offset(12f, 2f), Offset(12.405f, 2.072f),
                        Offset(12.76f, 2.28f), Offset(13.176f, 2.627f), Offset(13.616f, 2.959f), Offset(14.075f, 3.274f),
                        Offset(14.55f, 3.571f), Offset(15.038f, 3.846f), Offset(15.535f, 4.098f), Offset(16.039f, 4.323f),
                        Offset(16.545f, 4.52f), Offset(17.051f, 4.687f), Offset(17.552f, 4.82f), Offset(18.047f, 4.919f),
                        Offset(18.53f, 4.979f), Offset(19f, 5f), Offset(19.383f, 5.076f), Offset(19.707f, 5.293f),
                        Offset(19.924f, 5.617f), Offset(20f, 6f), Offset(20f, 13f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(9f, 12f), Offset(11f, 14f), Offset(15f, 10f)
                    )
                )
            )
        )
    }

    val MorphRestoreArrow: MorphIconData by lazy {
        MorphIconData(
            name = "RestoreArrow",
            strokes = listOf(
                MorphStroke(
                    listOf(
                        Offset(3f, 12f), Offset(3.173f, 13.756f), Offset(3.685f, 15.444f), Offset(4.517f, 17f),
                        Offset(5.636f, 18.364f), Offset(7f, 19.483f), Offset(8.556f, 20.315f), Offset(10.244f, 20.827f),
                        Offset(12f, 21f), Offset(13.756f, 20.827f), Offset(15.444f, 20.315f), Offset(17f, 19.483f),
                        Offset(18.364f, 18.364f), Offset(19.483f, 17f), Offset(20.315f, 15.444f), Offset(20.827f, 13.756f),
                        Offset(21f, 12f), Offset(20.827f, 10.244f), Offset(20.315f, 8.556f), Offset(19.483f, 7f),
                        Offset(18.364f, 5.636f), Offset(17f, 4.517f), Offset(15.444f, 3.685f), Offset(13.756f, 3.173f),
                        Offset(12f, 3f), Offset(11.468f, 3.017f), Offset(10.937f, 3.062f), Offset(10.41f, 3.137f),
                        Offset(9.888f, 3.24f), Offset(9.371f, 3.371f), Offset(8.863f, 3.531f), Offset(8.365f, 3.718f),
                        Offset(7.877f, 3.932f), Offset(7.402f, 4.172f), Offset(6.941f, 4.438f), Offset(6.494f, 4.728f),
                        Offset(6.065f, 5.043f), Offset(5.653f, 5.38f), Offset(5.26f, 5.74f), Offset(3f, 8f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(3f, 3f), Offset(3f, 8f), Offset(8f, 8f)
                    )
                )
            )
        )
    }

    val MorphInfoCircle: MorphIconData by lazy {
        MorphIconData(
            name = "InfoCircle",
            strokes = listOf(
                MorphStroke(
                    listOf(
                        Offset(12f, 16f), Offset(12f, 12f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(12f, 8f), Offset(12.01f, 8f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(2f, 12f), Offset(2.086f, 13.305f), Offset(2.341f, 14.588f), Offset(2.761f, 15.827f),
                        Offset(3.34f, 17f), Offset(4.066f, 18.088f), Offset(4.929f, 19.071f), Offset(5.912f, 19.934f),
                        Offset(7f, 20.66f), Offset(8.173f, 21.239f), Offset(9.412f, 21.659f), Offset(10.695f, 21.914f),
                        Offset(12f, 22f), Offset(13.305f, 21.914f), Offset(14.588f, 21.659f), Offset(15.827f, 21.239f),
                        Offset(17f, 20.66f), Offset(18.088f, 19.934f), Offset(19.071f, 19.071f), Offset(19.934f, 18.088f),
                        Offset(20.66f, 17f), Offset(21.239f, 15.827f), Offset(21.659f, 14.588f), Offset(21.914f, 13.305f),
                        Offset(22f, 12f), Offset(21.914f, 10.695f), Offset(21.659f, 9.412f), Offset(21.239f, 8.173f),
                        Offset(20.66f, 7f), Offset(19.934f, 5.912f), Offset(19.071f, 4.929f), Offset(18.088f, 4.066f),
                        Offset(17f, 3.34f), Offset(15.827f, 2.761f), Offset(14.588f, 2.341f), Offset(13.305f, 2.086f),
                        Offset(12f, 2f), Offset(10.695f, 2.086f), Offset(9.412f, 2.341f), Offset(8.173f, 2.761f),
                        Offset(7f, 3.34f), Offset(5.912f, 4.066f), Offset(4.929f, 4.929f), Offset(4.066f, 5.912f),
                        Offset(3.34f, 7f), Offset(2.761f, 8.173f), Offset(2.341f, 9.412f), Offset(2.086f, 10.695f),
                        Offset(2f, 12f)
                    )
                )
            )
        )
    }

    val MorphBulletList: MorphIconData by lazy {
        MorphIconData(
            name = "BulletList",
            strokes = listOf(
                MorphStroke(
                    listOf(
                        Offset(3f, 5f), Offset(3.01f, 5f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(3f, 12f), Offset(3.01f, 12f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(3f, 19f), Offset(3.01f, 19f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(8f, 5f), Offset(21f, 5f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(8f, 12f), Offset(21f, 12f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(8f, 19f), Offset(21f, 19f)
                    )
                )
            )
        )
    }

    val MorphFolder: MorphIconData by lazy {
        MorphIconData(
            name = "Folder",
            strokes = listOf(
                MorphStroke(
                    listOf(
                        Offset(20f, 20f), Offset(20.518f, 19.932f), Offset(21f, 19.732f), Offset(21.414f, 19.414f),
                        Offset(21.732f, 19f), Offset(21.932f, 18.518f), Offset(22f, 18f), Offset(22f, 8f),
                        Offset(21.932f, 7.482f), Offset(21.732f, 7f), Offset(21.414f, 6.586f), Offset(21f, 6.268f),
                        Offset(20.518f, 6.068f), Offset(20f, 6f), Offset(12.1f, 6f), Offset(11.605f, 5.943f),
                        Offset(11.14f, 5.765f), Offset(10.733f, 5.478f), Offset(10.41f, 5.1f), Offset(9.6f, 3.9f),
                        Offset(9.28f, 3.525f), Offset(8.878f, 3.239f), Offset(8.419f, 3.061f), Offset(7.93f, 3f),
                        Offset(4f, 3f), Offset(3.482f, 3.068f), Offset(3f, 3.268f), Offset(2.586f, 3.586f),
                        Offset(2.268f, 4f), Offset(2.068f, 4.482f), Offset(2f, 5f), Offset(2f, 18f),
                        Offset(2.068f, 18.518f), Offset(2.268f, 19f), Offset(2.586f, 19.414f), Offset(3f, 19.732f),
                        Offset(3.482f, 19.932f), Offset(4f, 20f), Offset(20f, 20f)
                    )
                )
            )
        )
    }

    val MorphEdit: MorphIconData by lazy {
        MorphIconData(
            name = "Edit",
            strokes = listOf(
                MorphStroke(
                    listOf(
                        Offset(21.174f, 6.812f), Offset(21.525f, 6.385f), Offset(21.785f, 5.898f), Offset(21.946f, 5.369f),
                        Offset(22f, 4.819f), Offset(21.946f, 4.269f), Offset(21.785f, 3.74f), Offset(21.525f, 3.253f),
                        Offset(21.174f, 2.825f), Offset(20.747f, 2.475f), Offset(20.26f, 2.214f), Offset(19.731f, 2.054f),
                        Offset(19.181f, 2f), Offset(18.631f, 2.054f), Offset(18.103f, 2.214f), Offset(17.615f, 2.474f),
                        Offset(17.188f, 2.825f), Offset(3.842f, 16.174f), Offset(3.68f, 16.357f), Offset(3.541f, 16.558f),
                        Offset(3.428f, 16.775f), Offset(3.342f, 17.004f), Offset(2.021f, 21.356f), Offset(2.015f, 21.622f),
                        Offset(2.147f, 21.853f), Offset(2.378f, 21.984f), Offset(2.644f, 21.978f), Offset(6.997f, 20.658f),
                        Offset(7.226f, 20.573f), Offset(7.443f, 20.46f), Offset(7.644f, 20.322f), Offset(7.827f, 20.161f),
                        Offset(21.174f, 6.812f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(15f, 5f), Offset(19f, 9f)
                    )
                )
            )
        )
    }

    val MorphNumberList: MorphIconData by lazy {
        MorphIconData(
            name = "NumberList",
            strokes = listOf(
                MorphStroke(
                    listOf(
                        Offset(11f, 5f), Offset(21f, 5f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(11f, 12f), Offset(21f, 12f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(11f, 19f), Offset(21f, 19f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(4f, 4f), Offset(5f, 4f), Offset(5f, 9f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(4f, 9f), Offset(6f, 9f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(6.5f, 20f), Offset(3.4f, 20f), Offset(3.489f, 19.668f), Offset(3.728f, 19.336f),
                        Offset(4.074f, 18.998f), Offset(4.484f, 18.647f), Offset(4.916f, 18.278f), Offset(5.326f, 17.885f),
                        Offset(5.672f, 17.462f), Offset(5.911f, 17.002f), Offset(6f, 16.5f), Offset(5.913f, 15.997f),
                        Offset(5.663f, 15.552f), Offset(5.277f, 15.217f), Offset(4.802f, 15.031f), Offset(4.292f, 15.014f),
                        Offset(3.806f, 15.17f), Offset(3.4f, 15.48f)
                    )
                )
            )
        )
    }

    val MorphEyeOpen: MorphIconData by lazy {
        MorphIconData(
            name = "EyeOpen",
            strokes = listOf(
                MorphStroke(
                    listOf(
                        Offset(2.062f, 12.348f), Offset(2.015f, 12.177f), Offset(1.999f, 12f), Offset(2.015f, 11.823f),
                        Offset(2.062f, 11.652f), Offset(2.512f, 10.696f), Offset(3.054f, 9.79f), Offset(3.682f, 8.94f),
                        Offset(4.391f, 8.157f), Offset(5.173f, 7.447f), Offset(6.021f, 6.817f), Offset(6.926f, 6.273f),
                        Offset(7.881f, 5.821f), Offset(8.875f, 5.465f), Offset(9.9f, 5.208f), Offset(10.945f, 5.053f),
                        Offset(12f, 5.001f), Offset(13.055f, 5.053f), Offset(14.1f, 5.208f), Offset(15.125f, 5.465f),
                        Offset(16.119f, 5.821f), Offset(17.074f, 6.273f), Offset(17.979f, 6.817f), Offset(18.827f, 7.447f),
                        Offset(19.609f, 8.157f), Offset(20.318f, 8.94f), Offset(20.946f, 9.79f), Offset(21.488f, 10.696f),
                        Offset(21.938f, 11.652f), Offset(21.985f, 11.823f), Offset(22.001f, 12f), Offset(21.985f, 12.177f),
                        Offset(21.938f, 12.348f), Offset(21.488f, 13.304f), Offset(20.946f, 14.21f), Offset(20.318f, 15.06f),
                        Offset(19.609f, 15.843f), Offset(18.827f, 16.553f), Offset(17.979f, 17.183f), Offset(17.074f, 17.727f),
                        Offset(16.119f, 18.179f), Offset(15.125f, 18.535f), Offset(14.1f, 18.792f), Offset(13.055f, 18.947f),
                        Offset(12f, 18.999f), Offset(10.945f, 18.947f), Offset(9.9f, 18.792f), Offset(8.875f, 18.535f),
                        Offset(7.881f, 18.179f), Offset(6.926f, 17.727f), Offset(6.021f, 17.183f), Offset(5.173f, 16.553f),
                        Offset(4.391f, 15.843f), Offset(3.682f, 15.06f), Offset(3.054f, 14.21f), Offset(2.512f, 13.304f),
                        Offset(2.062f, 12.348f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(9f, 12f), Offset(9.051f, 12.551f), Offset(9.203f, 13.084f), Offset(9.449f, 13.579f),
                        Offset(9.783f, 14.021f), Offset(10.192f, 14.394f), Offset(10.663f, 14.685f), Offset(11.179f, 14.885f),
                        Offset(11.723f, 14.987f), Offset(12.277f, 14.987f), Offset(12.821f, 14.885f), Offset(13.337f, 14.685f),
                        Offset(13.808f, 14.394f), Offset(14.217f, 14.021f), Offset(14.551f, 13.579f), Offset(14.797f, 13.084f),
                        Offset(14.949f, 12.551f), Offset(15f, 12f), Offset(14.949f, 11.449f), Offset(14.797f, 10.916f),
                        Offset(14.551f, 10.421f), Offset(14.217f, 9.979f), Offset(13.808f, 9.606f), Offset(13.337f, 9.315f),
                        Offset(12.821f, 9.115f), Offset(12.277f, 9.013f), Offset(11.723f, 9.013f), Offset(11.179f, 9.115f),
                        Offset(10.663f, 9.315f), Offset(10.192f, 9.606f), Offset(9.783f, 9.979f), Offset(9.449f, 10.421f),
                        Offset(9.203f, 10.916f), Offset(9.051f, 11.449f), Offset(9f, 12f)
                    )
                )
            )
        )
    }

    val MorphEyeClosed: MorphIconData by lazy {
        MorphIconData(
            name = "EyeClosed",
            strokes = listOf(
                MorphStroke(
                    listOf(
                        Offset(10.733f, 5.076f), Offset(11.312f, 5.023f), Offset(11.893f, 5.001f), Offset(12.474f, 5.011f),
                        Offset(13.054f, 5.052f), Offset(13.63f, 5.124f), Offset(14.202f, 5.228f), Offset(14.768f, 5.362f),
                        Offset(15.325f, 5.527f), Offset(15.873f, 5.721f), Offset(16.409f, 5.945f), Offset(16.933f, 6.198f),
                        Offset(17.442f, 6.478f), Offset(17.935f, 6.786f), Offset(18.411f, 7.119f), Offset(18.868f, 7.479f),
                        Offset(19.305f, 7.862f), Offset(19.72f, 8.268f), Offset(20.113f, 8.696f), Offset(20.483f, 9.145f),
                        Offset(20.827f, 9.613f), Offset(21.146f, 10.099f), Offset(21.438f, 10.602f), Offset(21.702f, 11.12f),
                        Offset(21.938f, 11.651f), Offset(21.985f, 11.822f), Offset(22.001f, 11.999f), Offset(21.985f, 12.176f),
                        Offset(21.938f, 12.347f), Offset(21.744f, 12.787f), Offset(21.531f, 13.219f), Offset(21.299f, 13.64f),
                        Offset(21.049f, 14.051f), Offset(20.78f, 14.45f), Offset(20.494f, 14.837f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(14.084f, 14.158f), Offset(13.657f, 14.501f), Offset(13.175f, 14.76f), Offset(12.654f, 14.928f),
                        Offset(12.111f, 14.998f), Offset(11.564f, 14.968f), Offset(11.032f, 14.84f), Offset(10.532f, 14.617f),
                        Offset(10.081f, 14.306f), Offset(9.694f, 13.919f), Offset(9.383f, 13.468f), Offset(9.16f, 12.968f),
                        Offset(9.032f, 12.436f), Offset(9.002f, 11.889f), Offset(9.072f, 11.346f), Offset(9.24f, 10.825f),
                        Offset(9.499f, 10.343f), Offset(9.842f, 9.916f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(17.479f, 17.499f), Offset(16.805f, 17.866f), Offset(16.106f, 18.185f), Offset(15.387f, 18.453f),
                        Offset(14.65f, 18.668f), Offset(13.899f, 18.831f), Offset(13.139f, 18.939f), Offset(12.373f, 18.993f),
                        Offset(11.606f, 18.993f), Offset(10.84f, 18.937f), Offset(10.08f, 18.827f), Offset(9.33f, 18.663f),
                        Offset(8.594f, 18.446f), Offset(7.875f, 18.177f), Offset(7.177f, 17.857f), Offset(6.503f, 17.488f),
                        Offset(5.858f, 17.072f), Offset(5.244f, 16.611f), Offset(4.664f, 16.108f), Offset(4.122f, 15.564f),
                        Offset(3.62f, 14.983f), Offset(3.161f, 14.368f), Offset(2.747f, 13.721f), Offset(2.38f, 13.047f),
                        Offset(2.062f, 12.348f), Offset(2.015f, 12.177f), Offset(1.999f, 12f), Offset(2.015f, 11.823f),
                        Offset(2.062f, 11.652f), Offset(2.277f, 11.165f), Offset(2.516f, 10.69f), Offset(2.778f, 10.227f),
                        Offset(3.062f, 9.777f), Offset(3.369f, 9.342f), Offset(3.696f, 8.923f), Offset(4.044f, 8.521f),
                        Offset(4.412f, 8.136f), Offset(4.798f, 7.77f), Offset(5.201f, 7.423f), Offset(5.622f, 7.097f),
                        Offset(6.058f, 6.792f), Offset(6.508f, 6.509f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(2f, 2f), Offset(22f, 22f)
                    )
                )
            )
        )
    }

    val MorphExternalLink: MorphIconData by lazy {
        MorphIconData(
            name = "ExternalLink",
            strokes = listOf(
                MorphStroke(
                    listOf(
                        Offset(15f, 3f), Offset(21f, 3f), Offset(21f, 9f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(10f, 14f), Offset(21f, 3f)
                    )
                ),
                MorphStroke(
                    listOf(
                        Offset(18f, 13f), Offset(18f, 19f), Offset(17.932f, 19.518f), Offset(17.732f, 20f),
                        Offset(17.414f, 20.414f), Offset(17f, 20.732f), Offset(16.518f, 20.932f), Offset(16f, 21f),
                        Offset(5f, 21f), Offset(4.482f, 20.932f), Offset(4f, 20.732f), Offset(3.586f, 20.414f),
                        Offset(3.268f, 20f), Offset(3.068f, 19.518f), Offset(3f, 19f), Offset(3f, 8f),
                        Offset(3.068f, 7.482f), Offset(3.268f, 7f), Offset(3.586f, 6.586f), Offset(4f, 6.268f),
                        Offset(4.482f, 6.068f), Offset(5f, 6f), Offset(11f, 6f)
                    )
                )
            )
        )
    }

    val MorphMenu: MorphIconData by lazy {
        MorphIconData(
            name = "Menu",
            strokes = listOf(
                MorphStroke(listOf(Offset(4f, 5f), Offset(20f, 5f))),
                MorphStroke(listOf(Offset(4f, 12f), Offset(20f, 12f))),
                MorphStroke(listOf(Offset(4f, 19f), Offset(20f, 19f)))
            )
        )
    }

    val MorphMoon: MorphIconData by lazy {
        MorphIconData(
            name = "Moon",
            strokes = listOf(
                MorphStroke(
                    listOf(
                        Offset(20.985f, 12.486f),
                        Offset(20.933f, 13.084f),
                        Offset(20.841f, 13.678f),
                        Offset(20.709f, 14.263f),
                        Offset(20.539f, 14.839f),
                        Offset(20.331f, 15.402f),
                        Offset(20.085f, 15.95f),
                        Offset(19.804f, 16.481f),
                        Offset(19.488f, 16.991f),
                        Offset(19.138f, 17.48f),
                        Offset(18.757f, 17.944f),
                        Offset(18.346f, 18.381f),
                        Offset(17.906f, 18.79f),
                        Offset(17.44f, 19.169f),
                        Offset(16.95f, 19.516f),
                        Offset(16.438f, 19.829f),
                        Offset(15.906f, 20.108f),
                        Offset(15.357f, 20.351f),
                        Offset(14.793f, 20.556f),
                        Offset(14.216f, 20.723f),
                        Offset(13.629f, 20.852f),
                        Offset(13.035f, 20.941f),
                        Offset(12.437f, 20.99f),
                        Offset(11.837f, 20.999f),
                        Offset(11.237f, 20.969f),
                        Offset(10.641f, 20.898f),
                        Offset(10.05f, 20.788f),
                        Offset(9.469f, 20.638f),
                        Offset(8.899f, 20.45f),
                        Offset(8.342f, 20.225f),
                        Offset(7.802f, 19.963f),
                        Offset(7.28f, 19.665f),
                        Offset(6.78f, 19.334f),
                        Offset(6.302f, 18.969f),
                        Offset(5.85f, 18.574f),
                        Offset(5.426f, 18.149f),
                        Offset(5.03f, 17.697f),
                        Offset(4.666f, 17.22f),
                        Offset(4.334f, 16.72f),
                        Offset(4.037f, 16.198f),
                        Offset(3.775f, 15.658f),
                        Offset(3.549f, 15.101f),
                        Offset(3.361f, 14.531f),
                        Offset(3.212f, 13.949f),
                        Offset(3.101f, 13.359f),
                        Offset(3.03f, 12.763f),
                        Offset(3f, 12.163f),
                        Offset(3.009f, 11.563f),
                        Offset(3.058f, 10.964f),
                        Offset(3.147f, 10.371f),
                        Offset(3.275f, 9.784f),
                        Offset(3.443f, 9.207f),
                        Offset(3.648f, 8.643f),
                        Offset(3.89f, 8.094f),
                        Offset(4.169f, 7.562f),
                        Offset(4.482f, 7.05f),
                        Offset(4.829f, 6.559f),
                        Offset(5.208f, 6.094f),
                        Offset(5.617f, 5.654f),
                        Offset(6.055f, 5.243f),
                        Offset(6.518f, 4.861f),
                        Offset(7.007f, 4.512f),
                        Offset(7.517f, 4.196f),
                        Offset(8.048f, 3.914f),
                        Offset(8.596f, 3.669f),
                        Offset(9.159f, 3.46f),
                        Offset(9.735f, 3.29f),
                        Offset(10.32f, 3.159f),
                        Offset(10.914f, 3.066f),
                        Offset(11.512f, 3.014f),
                        Offset(11.776f, 3.082f),
                        Offset(11.946f, 3.279f),
                        Offset(11.999f, 3.544f),
                        Offset(11.914f, 3.817f),
                        Offset(11.613f, 4.359f),
                        Offset(11.37f, 4.929f),
                        Offset(11.186f, 5.522f),
                        Offset(11.065f, 6.13f),
                        Offset(11.007f, 6.747f),
                        Offset(11.013f, 7.367f),
                        Offset(11.084f, 7.983f),
                        Offset(11.217f, 8.589f),
                        Offset(11.412f, 9.177f),
                        Offset(11.667f, 9.742f),
                        Offset(11.979f, 10.278f),
                        Offset(12.344f, 10.779f),
                        Offset(12.759f, 11.24f),
                        Offset(13.22f, 11.655f),
                        Offset(13.721f, 12.02f),
                        Offset(14.257f, 12.332f),
                        Offset(14.822f, 12.587f),
                        Offset(15.41f, 12.782f),
                        Offset(16.016f, 12.915f),
                        Offset(16.632f, 12.986f),
                        Offset(17.252f, 12.992f),
                        Offset(17.869f, 12.934f),
                        Offset(18.477f, 12.813f),
                        Offset(19.07f, 12.629f),
                        Offset(19.64f, 12.386f),
                        Offset(20.182f, 12.085f),
                        Offset(20.456f, 12f),
                        Offset(20.721f, 12.053f),
                        Offset(20.917f, 12.222f),
                        Offset(20.985f, 12.486f)
                    )
                )
            )
        )
    }

    val MorphCircleCheck: MorphIconData by lazy {
        MorphIconData(
            name = "CircleCheck",
            strokes = listOf(
                MorphStroke(
                    listOf(
                        Offset(2f, 12f),
                        Offset(2.018f, 12.604f),
                        Offset(2.073f, 13.205f),
                        Offset(2.164f, 13.803f),
                        Offset(2.291f, 14.393f),
                        Offset(2.453f, 14.975f),
                        Offset(2.65f, 15.546f),
                        Offset(2.881f, 16.104f),
                        Offset(3.145f, 16.647f),
                        Offset(3.442f, 17.173f),
                        Offset(3.77f, 17.681f),
                        Offset(4.128f, 18.167f),
                        Offset(4.515f, 18.631f),
                        Offset(4.929f, 19.071f),
                        Offset(5.369f, 19.485f),
                        Offset(5.833f, 19.872f),
                        Offset(6.319f, 20.23f),
                        Offset(6.827f, 20.558f),
                        Offset(7.353f, 20.855f),
                        Offset(7.896f, 21.119f),
                        Offset(8.454f, 21.35f),
                        Offset(9.025f, 21.547f),
                        Offset(9.607f, 21.709f),
                        Offset(10.197f, 21.836f),
                        Offset(10.795f, 21.927f),
                        Offset(11.396f, 21.982f),
                        Offset(12f, 22f),
                        Offset(12.604f, 21.982f),
                        Offset(13.205f, 21.927f),
                        Offset(13.803f, 21.836f),
                        Offset(14.393f, 21.709f),
                        Offset(14.975f, 21.547f),
                        Offset(15.546f, 21.35f),
                        Offset(16.104f, 21.119f),
                        Offset(16.647f, 20.855f),
                        Offset(17.173f, 20.558f),
                        Offset(17.681f, 20.23f),
                        Offset(18.167f, 19.872f),
                        Offset(18.631f, 19.485f),
                        Offset(19.071f, 19.071f),
                        Offset(19.485f, 18.631f),
                        Offset(19.872f, 18.167f),
                        Offset(20.23f, 17.681f),
                        Offset(20.558f, 17.173f),
                        Offset(20.855f, 16.647f),
                        Offset(21.119f, 16.104f),
                        Offset(21.35f, 15.546f),
                        Offset(21.547f, 14.975f),
                        Offset(21.709f, 14.393f),
                        Offset(21.836f, 13.803f),
                        Offset(21.927f, 13.205f),
                        Offset(21.982f, 12.604f),
                        Offset(22f, 12f),
                        Offset(21.982f, 11.396f),
                        Offset(21.927f, 10.795f),
                        Offset(21.836f, 10.197f),
                        Offset(21.709f, 9.607f),
                        Offset(21.547f, 9.025f),
                        Offset(21.35f, 8.454f),
                        Offset(21.119f, 7.896f),
                        Offset(20.855f, 7.353f),
                        Offset(20.558f, 6.827f),
                        Offset(20.23f, 6.319f),
                        Offset(19.872f, 5.833f),
                        Offset(19.485f, 5.369f),
                        Offset(19.071f, 4.929f),
                        Offset(18.631f, 4.515f),
                        Offset(18.167f, 4.128f),
                        Offset(17.681f, 3.77f),
                        Offset(17.173f, 3.442f),
                        Offset(16.647f, 3.145f),
                        Offset(16.104f, 2.881f),
                        Offset(15.546f, 2.65f),
                        Offset(14.975f, 2.453f),
                        Offset(14.393f, 2.291f),
                        Offset(13.803f, 2.164f),
                        Offset(13.205f, 2.073f),
                        Offset(12.604f, 2.018f),
                        Offset(12f, 2f),
                        Offset(11.396f, 2.018f),
                        Offset(10.795f, 2.073f),
                        Offset(10.197f, 2.164f),
                        Offset(9.607f, 2.291f),
                        Offset(9.025f, 2.453f),
                        Offset(8.454f, 2.65f),
                        Offset(7.896f, 2.881f),
                        Offset(7.353f, 3.145f),
                        Offset(6.827f, 3.442f),
                        Offset(6.319f, 3.77f),
                        Offset(5.833f, 4.128f),
                        Offset(5.369f, 4.515f),
                        Offset(4.929f, 4.929f),
                        Offset(4.515f, 5.369f),
                        Offset(4.128f, 5.833f),
                        Offset(3.77f, 6.319f),
                        Offset(3.442f, 6.827f),
                        Offset(3.145f, 7.353f),
                        Offset(2.881f, 7.896f),
                        Offset(2.65f, 8.454f),
                        Offset(2.453f, 9.025f),
                        Offset(2.291f, 9.607f),
                        Offset(2.164f, 10.197f),
                        Offset(2.073f, 10.795f),
                        Offset(2.018f, 11.396f),
                        Offset(2f, 12f)
                    )
                ),
                MorphStroke(listOf(Offset(9f, 12f), Offset(11f, 14f), Offset(15f, 10f)))
            )
        )
    }

    val MorphCircleX: MorphIconData by lazy {
        MorphIconData(
            name = "CircleX",
            strokes = listOf(
                MorphStroke(
                    listOf(
                        Offset(2f, 12f),
                        Offset(2.018f, 12.604f),
                        Offset(2.073f, 13.205f),
                        Offset(2.164f, 13.803f),
                        Offset(2.291f, 14.393f),
                        Offset(2.453f, 14.975f),
                        Offset(2.65f, 15.546f),
                        Offset(2.881f, 16.104f),
                        Offset(3.145f, 16.647f),
                        Offset(3.442f, 17.173f),
                        Offset(3.77f, 17.681f),
                        Offset(4.128f, 18.167f),
                        Offset(4.515f, 18.631f),
                        Offset(4.929f, 19.071f),
                        Offset(5.369f, 19.485f),
                        Offset(5.833f, 19.872f),
                        Offset(6.319f, 20.23f),
                        Offset(6.827f, 20.558f),
                        Offset(7.353f, 20.855f),
                        Offset(7.896f, 21.119f),
                        Offset(8.454f, 21.35f),
                        Offset(9.025f, 21.547f),
                        Offset(9.607f, 21.709f),
                        Offset(10.197f, 21.836f),
                        Offset(10.795f, 21.927f),
                        Offset(11.396f, 21.982f),
                        Offset(12f, 22f),
                        Offset(12.604f, 21.982f),
                        Offset(13.205f, 21.927f),
                        Offset(13.803f, 21.836f),
                        Offset(14.393f, 21.709f),
                        Offset(14.975f, 21.547f),
                        Offset(15.546f, 21.35f),
                        Offset(16.104f, 21.119f),
                        Offset(16.647f, 20.855f),
                        Offset(17.173f, 20.558f),
                        Offset(17.681f, 20.23f),
                        Offset(18.167f, 19.872f),
                        Offset(18.631f, 19.485f),
                        Offset(19.071f, 19.071f),
                        Offset(19.485f, 18.631f),
                        Offset(19.872f, 18.167f),
                        Offset(20.23f, 17.681f),
                        Offset(20.558f, 17.173f),
                        Offset(20.855f, 16.647f),
                        Offset(21.119f, 16.104f),
                        Offset(21.35f, 15.546f),
                        Offset(21.547f, 14.975f),
                        Offset(21.709f, 14.393f),
                        Offset(21.836f, 13.803f),
                        Offset(21.927f, 13.205f),
                        Offset(21.982f, 12.604f),
                        Offset(22f, 12f),
                        Offset(21.982f, 11.396f),
                        Offset(21.927f, 10.795f),
                        Offset(21.836f, 10.197f),
                        Offset(21.709f, 9.607f),
                        Offset(21.547f, 9.025f),
                        Offset(21.35f, 8.454f),
                        Offset(21.119f, 7.896f),
                        Offset(20.855f, 7.353f),
                        Offset(20.558f, 6.827f),
                        Offset(20.23f, 6.319f),
                        Offset(19.872f, 5.833f),
                        Offset(19.485f, 5.369f),
                        Offset(19.071f, 4.929f),
                        Offset(18.631f, 4.515f),
                        Offset(18.167f, 4.128f),
                        Offset(17.681f, 3.77f),
                        Offset(17.173f, 3.442f),
                        Offset(16.647f, 3.145f),
                        Offset(16.104f, 2.881f),
                        Offset(15.546f, 2.65f),
                        Offset(14.975f, 2.453f),
                        Offset(14.393f, 2.291f),
                        Offset(13.803f, 2.164f),
                        Offset(13.205f, 2.073f),
                        Offset(12.604f, 2.018f),
                        Offset(12f, 2f),
                        Offset(11.396f, 2.018f),
                        Offset(10.795f, 2.073f),
                        Offset(10.197f, 2.164f),
                        Offset(9.607f, 2.291f),
                        Offset(9.025f, 2.453f),
                        Offset(8.454f, 2.65f),
                        Offset(7.896f, 2.881f),
                        Offset(7.353f, 3.145f),
                        Offset(6.827f, 3.442f),
                        Offset(6.319f, 3.77f),
                        Offset(5.833f, 4.128f),
                        Offset(5.369f, 4.515f),
                        Offset(4.929f, 4.929f),
                        Offset(4.515f, 5.369f),
                        Offset(4.128f, 5.833f),
                        Offset(3.77f, 6.319f),
                        Offset(3.442f, 6.827f),
                        Offset(3.145f, 7.353f),
                        Offset(2.881f, 7.896f),
                        Offset(2.65f, 8.454f),
                        Offset(2.453f, 9.025f),
                        Offset(2.291f, 9.607f),
                        Offset(2.164f, 10.197f),
                        Offset(2.073f, 10.795f),
                        Offset(2.018f, 11.396f),
                        Offset(2f, 12f)
                    )
                ),
                MorphStroke(listOf(Offset(15f, 9f), Offset(9f, 15f))),
                MorphStroke(listOf(Offset(9f, 9f), Offset(15f, 15f)))
            )
        )
    }

    val MorphCircleAlert: MorphIconData by lazy {
        MorphIconData(
            name = "CircleAlert",
            strokes = listOf(
                MorphStroke(
                    listOf(
                        Offset(2f, 12f),
                        Offset(2.018f, 12.604f),
                        Offset(2.073f, 13.205f),
                        Offset(2.164f, 13.803f),
                        Offset(2.291f, 14.393f),
                        Offset(2.453f, 14.975f),
                        Offset(2.65f, 15.546f),
                        Offset(2.881f, 16.104f),
                        Offset(3.145f, 16.647f),
                        Offset(3.442f, 17.173f),
                        Offset(3.77f, 17.681f),
                        Offset(4.128f, 18.167f),
                        Offset(4.515f, 18.631f),
                        Offset(4.929f, 19.071f),
                        Offset(5.369f, 19.485f),
                        Offset(5.833f, 19.872f),
                        Offset(6.319f, 20.23f),
                        Offset(6.827f, 20.558f),
                        Offset(7.353f, 20.855f),
                        Offset(7.896f, 21.119f),
                        Offset(8.454f, 21.35f),
                        Offset(9.025f, 21.547f),
                        Offset(9.607f, 21.709f),
                        Offset(10.197f, 21.836f),
                        Offset(10.795f, 21.927f),
                        Offset(11.396f, 21.982f),
                        Offset(12f, 22f),
                        Offset(12.604f, 21.982f),
                        Offset(13.205f, 21.927f),
                        Offset(13.803f, 21.836f),
                        Offset(14.393f, 21.709f),
                        Offset(14.975f, 21.547f),
                        Offset(15.546f, 21.35f),
                        Offset(16.104f, 21.119f),
                        Offset(16.647f, 20.855f),
                        Offset(17.173f, 20.558f),
                        Offset(17.681f, 20.23f),
                        Offset(18.167f, 19.872f),
                        Offset(18.631f, 19.485f),
                        Offset(19.071f, 19.071f),
                        Offset(19.485f, 18.631f),
                        Offset(19.872f, 18.167f),
                        Offset(20.23f, 17.681f),
                        Offset(20.558f, 17.173f),
                        Offset(20.855f, 16.647f),
                        Offset(21.119f, 16.104f),
                        Offset(21.35f, 15.546f),
                        Offset(21.547f, 14.975f),
                        Offset(21.709f, 14.393f),
                        Offset(21.836f, 13.803f),
                        Offset(21.927f, 13.205f),
                        Offset(21.982f, 12.604f),
                        Offset(22f, 12f),
                        Offset(21.982f, 11.396f),
                        Offset(21.927f, 10.795f),
                        Offset(21.836f, 10.197f),
                        Offset(21.709f, 9.607f),
                        Offset(21.547f, 9.025f),
                        Offset(21.35f, 8.454f),
                        Offset(21.119f, 7.896f),
                        Offset(20.855f, 7.353f),
                        Offset(20.558f, 6.827f),
                        Offset(20.23f, 6.319f),
                        Offset(19.872f, 5.833f),
                        Offset(19.485f, 5.369f),
                        Offset(19.071f, 4.929f),
                        Offset(18.631f, 4.515f),
                        Offset(18.167f, 4.128f),
                        Offset(17.681f, 3.77f),
                        Offset(17.173f, 3.442f),
                        Offset(16.647f, 3.145f),
                        Offset(16.104f, 2.881f),
                        Offset(15.546f, 2.65f),
                        Offset(14.975f, 2.453f),
                        Offset(14.393f, 2.291f),
                        Offset(13.803f, 2.164f),
                        Offset(13.205f, 2.073f),
                        Offset(12.604f, 2.018f),
                        Offset(12f, 2f),
                        Offset(11.396f, 2.018f),
                        Offset(10.795f, 2.073f),
                        Offset(10.197f, 2.164f),
                        Offset(9.607f, 2.291f),
                        Offset(9.025f, 2.453f),
                        Offset(8.454f, 2.65f),
                        Offset(7.896f, 2.881f),
                        Offset(7.353f, 3.145f),
                        Offset(6.827f, 3.442f),
                        Offset(6.319f, 3.77f),
                        Offset(5.833f, 4.128f),
                        Offset(5.369f, 4.515f),
                        Offset(4.929f, 4.929f),
                        Offset(4.515f, 5.369f),
                        Offset(4.128f, 5.833f),
                        Offset(3.77f, 6.319f),
                        Offset(3.442f, 6.827f),
                        Offset(3.145f, 7.353f),
                        Offset(2.881f, 7.896f),
                        Offset(2.65f, 8.454f),
                        Offset(2.453f, 9.025f),
                        Offset(2.291f, 9.607f),
                        Offset(2.164f, 10.197f),
                        Offset(2.073f, 10.795f),
                        Offset(2.018f, 11.396f),
                        Offset(2f, 12f)
                    )
                ),
                MorphStroke(listOf(Offset(12f, 8f), Offset(12f, 12f))),
                MorphStroke(listOf(Offset(12f, 16f), Offset(12.01f, 16f)))
            )
        )
    }

    val MorphLoader: MorphIconData by lazy {
        MorphIconData(
            name = "Loader",
            strokes = listOf(
                MorphStroke(
                    listOf(
                        Offset(21f, 12f),
                        Offset(20.98f, 12.603f),
                        Offset(20.919f, 13.203f),
                        Offset(20.819f, 13.797f),
                        Offset(20.678f, 14.384f),
                        Offset(20.499f, 14.96f),
                        Offset(20.282f, 15.522f),
                        Offset(20.027f, 16.069f),
                        Offset(19.737f, 16.597f),
                        Offset(19.412f, 17.105f),
                        Offset(19.053f, 17.59f),
                        Offset(18.663f, 18.05f),
                        Offset(18.243f, 18.483f),
                        Offset(17.794f, 18.886f),
                        Offset(17.32f, 19.259f),
                        Offset(16.822f, 19.599f),
                        Offset(16.302f, 19.905f),
                        Offset(15.763f, 20.175f),
                        Offset(15.207f, 20.409f),
                        Offset(14.637f, 20.605f),
                        Offset(14.055f, 20.762f),
                        Offset(13.463f, 20.88f),
                        Offset(12.865f, 20.958f),
                        Offset(12.264f, 20.996f),
                        Offset(11.661f, 20.993f),
                        Offset(11.059f, 20.95f),
                        Offset(10.462f, 20.867f),
                        Offset(9.871f, 20.744f),
                        Offset(9.29f, 20.582f),
                        Offset(8.722f, 20.381f),
                        Offset(8.168f, 20.143f),
                        Offset(7.631f, 19.868f),
                        Offset(7.114f, 19.558f),
                        Offset(6.619f, 19.214f),
                        Offset(6.148f, 18.837f),
                        Offset(5.703f, 18.43f),
                        Offset(5.286f, 17.994f),
                        Offset(4.9f, 17.53f),
                        Offset(4.546f, 17.043f),
                        Offset(4.225f, 16.532f),
                        Offset(3.939f, 16.001f),
                        Offset(3.689f, 15.452f),
                        Offset(3.476f, 14.888f),
                        Offset(3.302f, 14.311f),
                        Offset(3.167f, 13.723f),
                        Offset(3.071f, 13.127f),
                        Offset(3.015f, 12.527f),
                        Offset(3f, 11.924f),
                        Offset(3.026f, 11.322f),
                        Offset(3.091f, 10.722f),
                        Offset(3.197f, 10.128f),
                        Offset(3.342f, 9.543f),
                        Offset(3.526f, 8.969f),
                        Offset(3.748f, 8.408f),
                        Offset(4.007f, 7.863f),
                        Offset(4.302f, 7.337f),
                        Offset(4.631f, 6.832f),
                        Offset(4.994f, 6.35f),
                        Offset(5.388f, 5.894f),
                        Offset(5.812f, 5.465f),
                        Offset(6.263f, 5.065f),
                        Offset(6.74f, 4.696f),
                        Offset(7.241f, 4.361f),
                        Offset(7.764f, 4.059f),
                        Offset(8.305f, 3.793f),
                        Offset(8.863f, 3.564f),
                        Offset(9.435f, 3.373f),
                        Offset(10.018f, 3.22f),
                        Offset(10.611f, 3.107f),
                        Offset(11.209f, 3.034f),
                        Offset(11.811f, 3.002f),
                        Offset(12.414f, 3.009f),
                        Offset(13.016f, 3.057f),
                        Offset(13.612f, 3.145f),
                        Offset(14.202f, 3.273f),
                        Offset(14.781f, 3.44f)
                    )
                )
            )
        )
    }

    val MorphTickDash: MorphIconData by lazy {
        MorphIconData(
            name = "TickDash",
            strokes = listOf(
                MorphStroke(listOf(Offset(7f, 12.5f), Offset(17f, 12.5f)))
            )
        )
    }

    val MorphTickCheck: MorphIconData by lazy {
        MorphIconData(
            name = "TickCheck",
            strokes = listOf(
                MorphStroke(listOf(Offset(6.5f, 12.8f), Offset(10.3f, 16.6f), Offset(17.5f, 8f)))
            )
        )
    }

    val MorphMic: MorphIconData by lazy {
        strokes(
            "Mic",
            box(9f, 3f, 15f, 15f, 3f),
            soft(6f, 5.5f to 11f, 5.5f to 18f, 18.5f to 18f, 18.5f to 11f),
            listOf(12f to 18f, 12f to 21f)
        )
    }

    val MorphAudioFile: MorphIconData by lazy {
        strokes(
            "AudioFile",
            ring(7f, 18f, 2.6f),
            listOf(9.6f to 18f, 9.6f to 5f),
            soft(1.5f, 9.6f to 5f, 19f to 3.5f, 19f to 15.5f),
            ring(16.4f, 15.8f, 2.6f)
        )
    }

    val MorphBookmark: MorphIconData by lazy {
        strokes("Bookmark", soft(1.6f, 6f to 3f, 18f to 3f, 18f to 21f, 12f to 16.5f, 6f to 21f, 6f to 3f))
    }

    val MorphLoop: MorphIconData by lazy {
        strokes(
            "Loop",
            listOf(17f to 2.5f, 20.5f to 6f, 17f to 9.5f),
            listOf(3.5f to 11.5f, 3.5f to 10f, 4f to 8.2f, 5.2f to 6.8f, 7f to 6.1f, 8.5f to 6f, 20.5f to 6f),
            listOf(7f to 21.5f, 3.5f to 18f, 7f to 14.5f),
            listOf(20.5f to 12.5f, 20.5f to 14f, 20f to 15.8f, 18.8f to 17.2f, 17f to 17.9f, 15.5f to 18f, 3.5f to 18f)
        )
    }

    val MorphSilence: MorphIconData by lazy {
        strokes(
            "Silence",
            listOf(4f to 7f, 4f to 17f),
            listOf(8f to 9.5f, 8f to 14.5f),
            dot(11.4f, 12f),
            dot(13.6f, 12f),
            listOf(17f to 9.5f, 17f to 14.5f),
            listOf(21f to 7f, 21f to 17f)
        )
    }

    val MorphLouder: MorphIconData by lazy {
        strokes(
            "Louder",
            listOf(4f to 10f, 4f to 14f),
            listOf(8f to 7f, 8f to 17f),
            listOf(12f to 3f, 12f to 21f),
            listOf(16f to 7f, 16f to 17f),
            listOf(20f to 10f, 20f to 14f)
        )
    }

    val MorphBackSome: MorphIconData by lazy {
        strokes(
            "BackSome",
            listOf(
                5f to 9f,
                7f to 6f,
                10f to 4.5f,
                14f to 4.5f,
                17.5f to 6.5f,
                19.5f to 10f,
                20f to 13.5f,
                18.5f to 17f,
                16f to 19f,
                12f to 20f,
                8f to 19f,
                5.5f to 16.5f
            ),
            soft(1f, 4f to 4f, 4.5f to 9.5f, 10f to 9.5f)
        )
    }

    val MorphForwardSome: MorphIconData by lazy {
        strokes(
            "ForwardSome",
            listOf(
                19f to 9f,
                17f to 6f,
                14f to 4.5f,
                10f to 4.5f,
                6.5f to 6.5f,
                4.5f to 10f,
                4f to 13.5f,
                5.5f to 17f,
                8f to 19f,
                12f to 20f,
                16f to 19f,
                18.5f to 16.5f
            ),
            soft(1f, 20f to 4f, 19.5f to 9.5f, 14f to 9.5f)
        )
    }

    private fun strokes(name: String, vararg lines: List<Pair<Float, Float>>): MorphIconData =
        MorphIconData(name, lines.map { line -> MorphStroke(line.map { Offset(it.first, it.second) }) })

    private fun dot(x: Float, y: Float) = listOf(x to y, x + 0.01f to y)

    private fun ring(x: Float, y: Float, radius: Float) = (0..24).map { step ->
        val angle = step * 2 * PI / 24
        (x + radius * cos(angle)).toFloat() to (y + radius * sin(angle)).toFloat()
    }

    private val page = arrayOf(
        soft(2f, 14f to 2f, 4f to 2f, 4f to 22f, 20f to 22f, 20f to 8f) + (14f to 2f),
        soft(1f, 14f to 2f, 14f to 8f, 20f to 8f)
    )

    private fun soft(radius: Float, vararg corners: Pair<Float, Float>): List<Pair<Float, Float>> {
        val isClosed = corners.first() == corners.last()
        val points = if (isClosed) corners.dropLast(1) else corners.toList()
        val line = points.indices.flatMap { i ->
            if (!isClosed && (i == 0 || i == points.lastIndex)) return@flatMap listOf(points[i])
            val (x, y) = points[i]
            val before = points[(i + points.size - 1) % points.size]
            val after = points[(i + 1) % points.size]
            fun toward(other: Pair<Float, Float>): Pair<Float, Float> {
                val length = hypot(other.first - x, other.second - y)
                val share = min(radius, length / 2) / length
                return x + (other.first - x) * share to y + (other.second - y) * share
            }
            val from = toward(before)
            val to = toward(after)
            (0..6).map { step ->
                val at = step / 6f
                val a = (1 - at) * (1 - at)
                val b = 1.17f * at * (1 - at)
                val c = at * at
                val sum = a + b + c
                (a * from.first + b * x + c * to.first) / sum to (a * from.second + b * y + c * to.second) / sum
            }
        }
        return if (isClosed) line + line.first() else line
    }

    private fun box(left: Float, top: Float, right: Float, bottom: Float, radius: Float = 2f) =
        soft(radius, left to top, right to top, right to bottom, left to bottom, left to top)

    val MorphMore: MorphIconData by lazy { strokes("More", ring(12f, 5f, 0.7f), ring(12f, 12f, 0.7f), ring(12f, 19f, 0.7f)) }

    val MorphSort: MorphIconData by lazy {
        strokes(
            "Sort",
            listOf(3f to 6f, 21f to 6f),
            listOf(6f to 12f, 18f to 12f),
            listOf(10f to 18f, 14f to 18f)
        )
    }

    val MorphList: MorphIconData by lazy {
        strokes("List", box(3f, 4f, 21f, 10f), box(3f, 14f, 21f, 20f))
    }

    val MorphGrid: MorphIconData by lazy {
        strokes("Grid", box(3f, 3f, 10f, 10f, 1f), box(14f, 3f, 21f, 10f, 1f), box(14f, 14f, 21f, 21f, 1f), box(3f, 14f, 10f, 21f, 1f))
    }

    val MorphDrag: MorphIconData by lazy {
        strokes("Drag", listOf(5f to 9f, 19f to 9f), listOf(5f to 15f, 19f to 15f))
    }

    val MorphFuse: MorphIconData by lazy {
        strokes(
            "Fuse",
            (0..40).map { step ->
                val angle = step * 2 * PI / 40
                (10 + 7 * cos(angle)).toFloat() to (15 + 7 * sin(angle)).toFloat()
            },
            listOf(15f to 10f, 17f to 8f, 17.6f to 6.4f, 19f to 5.4f),
            listOf(20.5f to 2f, 20.6f to 2.1f),
            listOf(22f to 5.5f, 22.1f to 5.6f)
        )
    }

    val MorphPalette: MorphIconData by lazy {
        strokes(
            "Palette",
            listOf(
                12f to 22f, 10.44f to 21.88f, 8.91f to 21.51f, 7.46f to 20.91f, 6.12f to 20.09f, 4.93f to 19.07f,
                3.91f to 17.88f, 3.09f to 16.54f, 2.49f to 15.09f,
                2.12f to 13.56f, 2f to 12f, 2.12f to 10.44f, 2.49f to 8.91f, 3.09f to 7.46f, 3.91f to 6.12f,
                4.93f to 4.93f, 6.12f to 3.91f, 7.46f to 3.09f,
                8.91f to 2.49f, 10.44f to 2.12f, 12f to 2f, 13.56f to 2.11f, 15.09f to 2.44f, 16.54f to 2.98f,
                17.88f to 3.72f, 19.07f to 4.64f, 20.09f to 5.71f,
                20.91f to 6.91f, 21.51f to 8.22f, 21.88f to 9.59f, 22f to 11f, 21.87f to 12.11f, 21.5f to 13.17f,
                20.91f to 14.12f, 20.12f to 14.91f, 19.17f to 15.5f,
                18.11f to 15.87f, 17f to 16f, 14.75f to 16f, 14.12f to 16.12f, 13.57f to 16.46f, 13.18f to 16.97f,
                13.01f to 17.59f, 13.07f to 18.23f, 13.35f to 18.8f,
                13.65f to 19.2f, 13.93f to 19.77f, 13.99f to 20.41f, 13.82f to 21.03f, 13.43f to 21.54f,
                12.88f to 21.88f, 12.25f to 22f, 12f to 22f
            ),
            dot(8.5f, 7.5f),
            dot(13.5f, 6.5f),
            dot(17.5f, 10.5f),
            dot(6.5f, 12.5f)
        )
    }

    val MorphPicture: MorphIconData by lazy {
        strokes(
            "Picture",
            box(3f, 3f, 21f, 21f),
            ring(9f, 9f, 2f),
            soft(2.4f, 21f to 15f, 16.5f to 10.5f, 6f to 21f)
        )
    }

    val MorphPage: MorphIconData by lazy { strokes("Page", *page) }

    val MorphCamera: MorphIconData by lazy {
        strokes(
            "Camera",
            soft(2f, 2f to 7f, 7f to 7f, 9.5f to 4f, 14.5f to 4f, 17f to 7f, 22f to 7f, 22f to 20f, 2f to 20f, 2f to 7f),
            ring(12f, 13f, 3f)
        )
    }

    val MorphCrop: MorphIconData by lazy {
        strokes(
            "Crop",
            soft(2f, 6f to 2f, 6f to 18f, 22f to 18f),
            soft(2f, 18f to 22f, 18f to 6f, 2f to 6f)
        )
    }

    val MorphEraser: MorphIconData by lazy {
        strokes(
            "Eraser",
            soft(2.6f, 7f to 21f, 1f to 15f, 14f to 2f, 23f to 11f, 13f to 21f),
            listOf(22f to 21f, 7f to 21f),
            listOf(5f to 11f, 14f to 20f)
        )
    }

    val MorphDropper: MorphIconData by lazy {
        strokes(
            "Dropper",
            listOf(12f to 9f, 3.6f to 17.4f, 3f to 18.8f, 3f to 20.2f, 2f to 22f, 3.8f to 21f, 5.2f to 21f, 6.6f to 20.4f, 15f to 12f),
            soft(1.2f, 18f to 9f, 19.4f to 10.4f, 16.4f to 13.4f, 10.6f to 7.6f, 13.6f to 4.6f, 15f to 6f, 19f to 2f, 22f to 5f, 18f to 9f)
        )
    }

    val MorphBucket: MorphIconData by lazy {
        strokes(
            "Bucket",
            soft(2f, 19f to 11f, 11f to 3f, 1.4f to 12.6f, 9f to 20.6f, 19f to 11f),
            listOf(5f to 2f, 10f to 7f),
            listOf(2.2f to 13f, 17f to 13f),
            listOf(
                20f to 16f,
                19.5f to 17.2f,
                18.6f to 18.4f,
                18f to 20f,
                18.6f to 21.4f,
                20f to 22f,
                21.4f to 21.4f,
                22f to 20f,
                21.4f to 18.4f,
                20.5f to 17.2f,
                20f to 16f
            )
        )
    }

    val MorphHighlighter: MorphIconData by lazy {
        strokes(
            "Highlighter",
            listOf(9f to 11f, 3f to 17f, 3f to 20f, 12f to 20f, 15f to 17f),
            soft(2.2f, 22f to 12f, 16f to 18f, 8f to 10f, 14f to 4f)
        )
    }

    val MorphPointer: MorphIconData by lazy {
        strokes(
            "Pointer",
            soft(1.4f, 3.2f to 3.2f, 10.8f to 22f, 13.6f to 13.6f, 22f to 10.8f, 3.2f to 3.2f)
        )
    }

    val MorphLetter: MorphIconData by lazy {
        strokes(
            "Letter",
            soft(1f, 4f to 7f, 4f to 4f, 20f to 4f, 20f to 7f),
            listOf(9f to 20f, 15f to 20f),
            listOf(12f to 4f, 12f to 20f)
        )
    }

    val MorphSpot: MorphIconData by lazy {
        strokes(
            "Spot",
            listOf(
                4f to 10f,
                4.15f to 8.44f,
                4.61f to 6.94f,
                5.35f to 5.56f,
                6.34f to 4.34f,
                7.56f to 3.35f,
                8.94f to 2.61f,
                10.44f to 2.15f,
                12f to 2f,
                13.56f to 2.15f,
                15.06f to 2.61f,
                16.44f to 3.35f,
                17.66f to 4.34f,
                18.65f to 5.56f,
                19.39f to 6.94f,
                19.85f to 8.44f,
                20f to 10f,
                19.76f to 11.87f,
                19.11f to 13.72f,
                18.15f to 15.5f,
                17f to 17.17f,
                15.76f to 18.68f,
                14.54f to 19.98f,
                13.45f to 21.04f,
                12.6f to 21.8f,
                12f to 22f,
                11.4f to 21.8f,
                10.55f to 21.04f,
                9.46f to 19.98f,
                8.24f to 18.68f,
                7f to 17.17f,
                5.85f to 15.5f,
                4.89f to 13.72f,
                4.24f to 11.87f,
                4f to 10f
            ),
            ring(12f, 10f, 3f)
        )
    }

    val MorphShowAll: MorphIconData by lazy {
        strokes(
            "ShowAll",
            soft(2f, 3f to 8f, 3f to 3f, 8f to 3f),
            soft(2f, 16f to 3f, 21f to 3f, 21f to 8f),
            soft(2f, 21f to 16f, 21f to 21f, 16f to 21f),
            soft(2f, 8f to 21f, 3f to 21f, 3f to 16f)
        )
    }

    val MorphOrder: MorphIconData by lazy {
        strokes(
            "Order", soft(1.5f, 12f to 3f, 21f to 8f, 12f to 13f, 3f to 8f, 12f to 3f), soft(1.5f, 3f to 12.5f, 12f to 17.5f, 21f to 12.5f),
            soft(1.5f, 3f to 16.5f, 12f to 21.5f, 21f to 16.5f)
        )
    }

    val MorphTurn: MorphIconData by lazy {
        strokes(
            "Turn",
            (0..20).map { step ->
                (-0.6 + step * (2 * PI - 0.9) / 20).let { (12 + 8.5 * cos(it)).toFloat() to (12.5 + 8.5 * sin(it)).toFloat() }
            }.reversed(),
            listOf(20.5f to 2.5f, 20f to 7.8f, 14.8f to 7.4f)
        )
    }

    val MorphFlipAcross: MorphIconData by lazy {
        strokes(
            "FlipAcross",
            listOf(12f to 3f, 12f to 21f),
            soft(1f, 9f to 6f, 9f to 18f, 2.5f to 18f, 9f to 6f),
            soft(1f, 15f to 6f, 15f to 18f, 21.5f to 18f, 15f to 6f)
        )
    }

    val MorphFlipDown: MorphIconData by lazy {
        strokes(
            "FlipDown",
            listOf(3f to 12f, 21f to 12f),
            soft(1f, 6f to 9f, 18f to 9f, 18f to 2.5f, 6f to 9f),
            soft(1f, 6f to 15f, 18f to 15f, 18f to 21.5f, 6f to 15f)
        )
    }

    val MorphCut: MorphIconData by lazy {
        strokes("Cut", ring(6f, 6f, 3f), ring(6f, 18f, 3f), listOf(8.5f to 7.8f, 20f to 17f), listOf(8.5f to 16.2f, 20f to 7f))
    }

    val MorphGroup: MorphIconData by lazy {
        strokes(
            "Group",
            soft(2f, 3f to 3f, 14f to 3f, 14f to 14f, 3f to 14f, 3f to 3f),
            soft(2f, 10f to 10f, 21f to 10f, 21f to 21f, 10f to 21f, 10f to 10f)
        )
    }

    val MorphBold: MorphIconData by lazy {
        strokes(
            "Bold",
            soft(4f, 7f to 4f, 15.5f to 4f, 15.5f to 12f, 7f to 12f, 7f to 4f),
            soft(4f, 7f to 12f, 17f to 12f, 17f to 20f, 7f to 20f, 7f to 12f)
        )
    }

    val MorphSideLeft: MorphIconData by lazy {
        strokes("SideLeft", listOf(4f to 6f, 20f to 6f), listOf(4f to 12f, 14f to 12f), listOf(4f to 18f, 17f to 18f))
    }

    val MorphSideMiddle: MorphIconData by lazy {
        strokes("SideMiddle", listOf(4f to 6f, 20f to 6f), listOf(7f to 12f, 17f to 12f), listOf(5.5f to 18f, 18.5f to 18f))
    }

    val MorphSideRight: MorphIconData by lazy {
        strokes("SideRight", listOf(4f to 6f, 20f to 6f), listOf(10f to 12f, 20f to 12f), listOf(7f to 18f, 20f to 18f))
    }

    val MorphLineSolid: MorphIconData by lazy {
        strokes("LineSolid", listOf(4f to 12f, 9f to 12f), listOf(9f to 12f, 15f to 12f), listOf(15f to 12f, 20f to 12f))
    }

    val MorphLineDashed: MorphIconData by lazy {
        strokes("LineDashed", listOf(3f to 12f, 6.5f to 12f), listOf(10.2f to 12f, 13.8f to 12f), listOf(17.5f to 12f, 21f to 12f))
    }

    val MorphLineDotted: MorphIconData by lazy { strokes("LineDotted", ring(5f, 12f, 0.6f), ring(12f, 12f, 0.6f), ring(19f, 12f, 0.6f)) }

    val MorphDrop: MorphIconData by lazy {
        strokes(
            "Drop",
            listOf(
                12f to 22f,
                13.37f to 21.87f,
                14.68f to 21.47f,
                15.89f to 20.82f,
                16.95f to 19.95f,
                17.82f to 18.89f,
                18.47f to 17.68f,
                18.87f to 16.37f,
                19f to 15f,
                18.88f to 13.81f,
                18.52f to 12.66f,
                17.92f to 11.55f,
                17.08f to 10.49f,
                16f to 9.5f,
                14.86f to 8.45f,
                13.87f to 7.24f,
                13.05f to 5.91f,
                12.42f to 4.48f,
                12f to 3f,
                11.58f to 4.48f,
                10.95f to 5.91f,
                10.13f to 7.24f,
                9.14f to 8.45f,
                8f to 9.5f,
                6.92f to 10.49f,
                6.08f to 11.55f,
                5.48f to 12.66f,
                5.12f to 13.81f,
                5f to 15f,
                5.13f to 16.37f,
                5.53f to 17.68f,
                6.18f to 18.89f,
                7.05f to 19.95f,
                8.11f to 20.82f,
                9.32f to 21.47f,
                10.63f to 21.87f,
                12f to 22f
            )
        )
    }

    val MorphClipboard: MorphIconData by lazy {
        strokes(
            "Clipboard",
            box(8f, 2f, 16f, 6f, 1f),
            soft(2f, 16f to 4f, 20f to 4f, 20f to 22f, 4f to 22f, 4f to 4f, 8f to 4f)
        )
    }

    val MorphSketch: MorphIconData by lazy {
        strokes(
            "Sketch",
            box(3f, 3f, 21f, 21f),
            listOf(
                7f to 15f,
                7.49f to 12.42f,
                8.07f to 10.64f,
                8.72f to 9.62f,
                9.41f to 9.3f,
                10.13f to 9.62f,
                10.83f to 10.54f,
                11.5f to 12f,
                12.2f to 13.46f,
                12.98f to 14.38f,
                13.82f to 14.7f,
                14.68f to 14.38f,
                15.52f to 13.36f,
                16.3f to 11.58f,
                17f to 9f
            )
        )
    }

    val MorphTextPage: MorphIconData by lazy {
        strokes("TextPage", *page, listOf(8f to 13f, 16f to 13f), listOf(8f to 17f, 14f to 17f))
    }

    val MorphImport: MorphIconData by lazy {
        strokes(
            "Import",
            soft(2f, 3f to 14f, 3f to 21f, 21f to 21f, 21f to 14f),
            listOf(12f to 3f, 12f to 15f),
            listOf(7f to 10f, 12f to 15f, 17f to 10f)
        )
    }

    val MorphBackup: MorphIconData by lazy {
        strokes(
            "Backup",
            box(2f, 3f, 22f, 8f, 1f),
            soft(2f, 4f to 8f, 4f to 21f, 20f to 21f, 20f to 8f),
            listOf(10f to 12f, 14f to 12f)
        )
    }

    val MorphStorage: MorphIconData by lazy {
        strokes("Storage", box(3f, 4f, 21f, 11f), box(3f, 13f, 21f, 20f), ring(7f, 7.5f, 0.5f), ring(7f, 16.5f, 0.5f))
    }
}
