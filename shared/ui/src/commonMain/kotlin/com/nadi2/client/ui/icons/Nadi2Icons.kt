package com.nadi2.client.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/*
 * Lucide icons (https://lucide.dev, ISC licence, see NOTICE) as Compose vectors: the same icon set
 * and the same 1.75 stroke the other Nadi2 apps draw, on a 24-unit grid. Generated from the SVG
 * sources; circles, rects and lines are written as path data. Tint them with [Nadi2Icon].
 * To add an icon, convert its Lucide SVG the same way: each shape becomes path data on the
 * 24-unit grid, drawn with the stroke settings below.
 */

/** The stroke width every Nadi2 icon is drawn with, in 24-unit grid units. */
const val ICON_STROKE: Float = 1.75f

object Nadi2Icons {
    val AlarmClock: ImageVector by lazy {
        lucide(
            "AlarmClock",
            "M4 13a8 8 0 1 0 16 0a8 8 0 1 0 -16 0",
            "M12 9v4l2 2",
            "M5 3 2 6",
            "m22 6-3-3",
            "M6.38 18.7 4 21",
            "M17.64 18.67 20 21",
        )
    }

    val Archive: ImageVector by lazy {
        lucide(
            "Archive",
            "M3 3h18a1 1 0 0 1 1 1v3a1 1 0 0 1 -1 1h-18a1 1 0 0 1 -1 -1v-3a1 1 0 0 1 1 -1Z",
            "M4 8v11a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8",
            "M10 12h4",
        )
    }

    val ArrowDown: ImageVector by lazy {
        lucide(
            "ArrowDown",
            "M12 5v14",
            "m19 12-7 7-7-7",
        )
    }

    val ArrowUpRight: ImageVector by lazy {
        lucide(
            "ArrowUpRight",
            "M7 7h10v10",
            "M7 17 17 7",
        )
    }

    val ArrowUp: ImageVector by lazy {
        lucide(
            "ArrowUp",
            "m5 12 7-7 7 7",
            "M12 19V5",
        )
    }

    val AudioLines: ImageVector by lazy {
        lucide(
            "AudioLines",
            "M2 10v3",
            "M6 6v11",
            "M10 3v18",
            "M14 8v7",
            "M18 5v13",
            "M22 10v3",
        )
    }

    val Bell: ImageVector by lazy {
        lucide(
            "Bell",
            "M10.268 21a2 2 0 0 0 3.464 0",
            "M3.262 15.326A1 1 0 0 0 4 17h16a1 1 0 0 0 .74-1.673C19.41 13.956 18 12.499 18 8A6 6 0 0 0 6 8c0 4.499-1.411 5.956-2.738 7.326",
        )
    }

    val Blocks: ImageVector by lazy {
        lucide(
            "Blocks",
            "M10 22V7a1 1 0 0 0-1-1H4a2 2 0 0 0-2 2v12a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-5a1 1 0 0 0-1-1H2",
            "M15 2h6a1 1 0 0 1 1 1v6a1 1 0 0 1 -1 1h-6a1 1 0 0 1 -1 -1v-6a1 1 0 0 1 1 -1Z",
        )
    }

    val BookOpen: ImageVector by lazy {
        lucide(
            "BookOpen",
            "M12 7v14",
            "M3 18a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1h5a4 4 0 0 1 4 4 4 4 0 0 1 4-4h5a1 1 0 0 1 1 1v13a1 1 0 0 1-1 1h-6a3 3 0 0 0-3 3 3 3 0 0 0-3-3z",
        )
    }

    val Bot: ImageVector by lazy {
        lucide(
            "Bot",
            "M12 8V4H8",
            "M6 8h12a2 2 0 0 1 2 2v8a2 2 0 0 1 -2 2h-12a2 2 0 0 1 -2 -2v-8a2 2 0 0 1 2 -2Z",
            "M2 14h2",
            "M20 14h2",
            "M15 13v2",
            "M9 13v2",
        )
    }

    val Brain: ImageVector by lazy {
        lucide(
            "Brain",
            "M12 18V5",
            "M15 13a4.17 4.17 0 01-3-4 4.17 4.17 0 01-3 4",
            "M17.707 6.294A3 3 0 1012 5a3 3 0 10-5.707 1.294",
            "M17.996 5.125a4 4 0 012.526 5.77",
            "M18 18a4 4 0 002-7.465",
            "M19.967 17.482a4 4 0 11-7.967.517 4 4 0 11-7.967-.517",
            "M6 18a4 4 0 01-2-7.465",
            "M6.004 5.125a4 4 0 00-2.526 5.77",
        )
    }

    val ChartColumn: ImageVector by lazy {
        lucide(
            "ChartColumn",
            "M3 3v16a2 2 0 0 0 2 2h16",
            "M18 17V9",
            "M13 17V5",
            "M8 17v-3",
        )
    }

    val Calendar: ImageVector by lazy {
        lucide(
            "Calendar",
            "M8 2v3",
            "M16 2v3",
            "M5 3h14a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2z",
            "M3 9h18",
        )
    }

    val CalendarPlus: ImageVector by lazy {
        lucide(
            "CalendarPlus",
            "M16 18h6",
            "M16 2v3",
            "M19 15v6",
            "M21 11.5V5a2 2 0 0 0-2-2H5a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h8.3",
            "M3 9h18",
            "M8 2v3",
        )
    }

    val CalendarDays: ImageVector by lazy {
        lucide(
            "CalendarDays",
            "M8 2v3",
            "M16 2v3",
            "M5 3h14a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2z",
            "M3 9h18",
            "M8 13L8.01 13",
            "M12 13L12.01 13",
            "M16 13L16.01 13",
            "M8 17L8.01 17",
            "M12 17L12.01 17",
            "M16 17L16.01 17",
        )
    }

    val Camera: ImageVector by lazy {
        lucide(
            "Camera",
            "M13.997 4a2 2 0 0 1 1.76 1.05l.486.9A2 2 0 0 0 18.003 7H20a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V9a2 2 0 0 1 2-2h1.997a2 2 0 0 0 1.759-1.048l.489-.904A2 2 0 0 1 10.004 4z",
            "M9 13a3 3 0 1 0 6 0a3 3 0 1 0 -6 0",
        )
    }

    val Check: ImageVector by lazy {
        lucide(
            "Check",
            "M20 6 9 17l-5-5",
        )
    }

    val ChevronDown: ImageVector by lazy {
        lucide(
            "ChevronDown",
            "m6 9 6 6 6-6",
        )
    }

    val ChevronLeft: ImageVector by lazy {
        lucide(
            "ChevronLeft",
            "m15 18-6-6 6-6",
        )
    }

    val ChevronRight: ImageVector by lazy {
        lucide(
            "ChevronRight",
            "m9 18 6-6-6-6",
        )
    }

    val ChevronsUpDown: ImageVector by lazy {
        lucide(
            "ChevronsUpDown",
            "m7 15 5 5 5-5",
            "m7 9 5-5 5 5",
        )
    }

    val CircleAlert: ImageVector by lazy {
        lucide(
            "CircleAlert",
            "M2 12a10 10 0 1 0 20 0a10 10 0 1 0 -20 0",
            "M12 8L12 12",
            "M12 16L12.01 16",
        )
    }

    val CircleCheck: ImageVector by lazy {
        lucide(
            "CircleCheck",
            "M2 12a10 10 0 1 0 20 0a10 10 0 1 0 -20 0",
            "m16 9-5.5 5.5L8 12",
        )
    }

    val CirclePause: ImageVector by lazy {
        lucide(
            "CirclePause",
            "M2 12a10 10 0 1 0 20 0a10 10 0 1 0 -20 0",
            "M10 15L10 9",
            "M14 15L14 9",
        )
    }

    val CircleQuestionMark: ImageVector by lazy {
        lucide(
            "CircleQuestionMark",
            "M2 12a10 10 0 1 0 20 0a10 10 0 1 0 -20 0",
            "M9.09 9a3 3 0 0 1 5.83 1c0 2-3 3-3 3",
            "M12 17L12.01 17",
        )
    }

    val CircleUser: ImageVector by lazy {
        lucide(
            "CircleUser",
            "M2 12a10 10 0 1 0 20 0a10 10 0 1 0 -20 0",
            "M9 10a3 3 0 1 0 6 0a3 3 0 1 0 -6 0",
            "M7 20.662V19a2 2 0 0 1 2-2h6a2 2 0 0 1 2 2v1.662",
        )
    }

    val ArrowLeftRight: ImageVector by lazy {
        lucide("ArrowLeftRight", "m16 3 4 4-4 4", "M20 7H4", "m8 21-4-4 4-4", "M4 17h16")
    }

    val ChevronUp: ImageVector by lazy {
        lucide("ChevronUp", "m18 15-6-6-6 6")
    }

    val CircleDollarSign: ImageVector by lazy {
        lucide(
            "CircleDollarSign",
            "M2 12a10 10 0 1 0 20 0a10 10 0 1 0 -20 0Z",
            "M16 8h-6a2 2 0 1 0 0 4h4a2 2 0 1 1 0 4H8",
            "M12 18V6",
        )
    }

    val CircleX: ImageVector by lazy {
        lucide(
            "CircleX",
            "M2 12a10 10 0 1 0 20 0a10 10 0 1 0 -20 0",
            "m15 9-6 6",
            "m9 9 6 6",
        )
    }

    val Clock: ImageVector by lazy {
        lucide(
            "Clock",
            "M2 12a10 10 0 1 0 20 0a10 10 0 1 0 -20 0",
            "M12 6v6l4 2",
        )
    }

    val Building2: ImageVector by lazy {
        lucide(
            "Building2",
            "M10 12h4",
            "M10 8h4",
            "M14 21v-3a2 2 0 0 0-4 0v3",
            "M6 10H4a2 2 0 0 0-2 2v7a2 2 0 0 0 2 2h16a2 2 0 0 0 2-2V9a2 2 0 0 0-2-2h-2",
            "M6 21V5a2 2 0 0 1 2-2h8a2 2 0 0 1 2 2v16",
        )
    }

    val Clipboard: ImageVector by lazy {
        lucide(
            "Clipboard",
            "M9 2h6a1 1 0 0 1 1 1v2a1 1 0 0 1 -1 1h-6a1 1 0 0 1 -1 -1v-2a1 1 0 0 1 1 -1Z",
            "M16 4h2a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2h2",
        )
    }

    val ClipboardList: ImageVector by lazy {
        lucide(
            "ClipboardList",
            "M9 2h6a1 1 0 0 1 1 1v2a1 1 0 0 1 -1 1h-6a1 1 0 0 1 -1 -1v-2a1 1 0 0 1 1 -1Z",
            "M16 4h2a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2h2",
            "M12 11h4",
            "M12 16h4",
            "M8 11h.01",
            "M8 16h.01",
        )
    }

    val Copy: ImageVector by lazy {
        lucide(
            "Copy",
            "M10 8h10a2 2 0 0 1 2 2v10a2 2 0 0 1 -2 2h-10a2 2 0 0 1 -2 -2v-10a2 2 0 0 1 2 -2Z",
            "M4 16c-1.1 0-2-.9-2-2V4c0-1.1.9-2 2-2h10c1.1 0 2 .9 2 2",
        )
    }

    val CornerUpLeft: ImageVector by lazy {
        lucide(
            "CornerUpLeft",
            "M20 20v-7a4 4 0 0 0-4-4H4",
            "M9 14 4 9l5-5",
        )
    }

    val CreditCard: ImageVector by lazy {
        lucide(
            "CreditCard",
            "M4 5h16a2 2 0 0 1 2 2v10a2 2 0 0 1 -2 2h-16a2 2 0 0 1 -2 -2v-10a2 2 0 0 1 2 -2Z",
            "M2 10h20",
        )
    }

    val Cpu: ImageVector by lazy {
        lucide(
            "Cpu",
            "M12 20v2",
            "M12 2v2",
            "M17 20v2",
            "M17 2v2",
            "M2 12h2",
            "M2 17h2",
            "M2 7h2",
            "M20 12h2",
            "M20 17h2",
            "M20 7h2",
            "M7 20v2",
            "M7 2v2",
            "M6 4h12a2 2 0 0 1 2 2v12a2 2 0 0 1 -2 2h-12a2 2 0 0 1 -2 -2v-12a2 2 0 0 1 2 -2Z",
            "M9 8h6a1 1 0 0 1 1 1v6a1 1 0 0 1 -1 1h-6a1 1 0 0 1 -1 -1v-6a1 1 0 0 1 1 -1Z",
        )
    }

    val Download: ImageVector by lazy {
        lucide(
            "Download",
            "M12 15V3",
            "M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4",
            "m7 10 5 5 5-5",
        )
    }

    val Ellipsis: ImageVector by lazy {
        lucide(
            "Ellipsis",
            "M11 12a1 1 0 1 0 2 0a1 1 0 1 0 -2 0",
            "M18 12a1 1 0 1 0 2 0a1 1 0 1 0 -2 0",
            "M4 12a1 1 0 1 0 2 0a1 1 0 1 0 -2 0",
        )
    }

    val Eraser: ImageVector by lazy {
        lucide(
            "Eraser",
            "M21 21H8a2 2 0 0 1-1.42-.587l-3.994-3.999a2 2 0 0 1 0-2.828l10-10a2 2 0 0 1 2.829 0l5.999 6a2 2 0 0 1 0 2.828L12.834 21",
            "m5.082 11.09 8.828 8.828",
        )
    }

    val ExternalLink: ImageVector by lazy {
        lucide(
            "ExternalLink",
            "M15 3h6v6",
            "M10 14 21 3",
            "M18 13v6a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h6",
        )
    }

    val Eye: ImageVector by lazy {
        lucide(
            "Eye",
            "M2.062 12.348a1 1 0 0 1 0-.696 10.75 10.75 0 0 1 19.876 0 1 1 0 0 1 0 .696 10.75 10.75 0 0 1-19.876 0",
            "M9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0",
        )
    }

    val EyeOff: ImageVector by lazy {
        lucide(
            "EyeOff",
            "M10.733 5.076a10.744 10.744 0 0 1 11.205 6.575 1 1 0 0 1 0 .696 10.747 10.747 0 0 1-1.444 2.49",
            "M14.084 14.158a3 3 0 0 1-4.242-4.242",
            "M17.479 17.499a10.75 10.75 0 0 1-15.417-5.151 1 1 0 0 1 0-.696 10.75 10.75 0 0 1 4.446-5.143",
            "m2 2 20 20",
        )
    }

    val LoaderCircle: ImageVector by lazy {
        lucide(
            "LoaderCircle",
            "M21 12a9 9 0 1 1-6.219-8.56",
        )
    }

    val Link: ImageVector by lazy {
        lucide(
            "Link",
            "M10 13a5 5 0 0 0 7.54.54l3-3a5 5 0 0 0-7.07-7.07l-1.72 1.71",
            "M14 11a5 5 0 0 0-7.54-.54l-3 3a5 5 0 0 0 7.07 7.07l1.71-1.71",
        )
    }

    val SquareArrowOutUpRight: ImageVector by lazy {
        lucide(
            "SquareArrowOutUpRight",
            "M21 13v6a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h6",
            "m21 3-9 9",
            "M15 3h6v6",
        )
    }

    val FileDown: ImageVector by lazy {
        lucide(
            "FileDown",
            "M15 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V7Z",
            "M14 2v4a2 2 0 0 0 2 2h4",
            "M12 18v-6",
            "m9 15 3 3 3-3",
        )
    }

    val FileText: ImageVector by lazy {
        lucide(
            "FileText",
            "M6 22a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h8a2.4 2.4 0 0 1 1.704.706l3.588 3.588A2.4 2.4 0 0 1 20 8v12a2 2 0 0 1-2 2z",
            "M14 2v5a1 1 0 0 0 1 1h5",
            "M10 9H8",
            "M16 13H8",
            "M16 17H8",
        )
    }

    val File: ImageVector by lazy {
        lucide(
            "File",
            "M6 22a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h8a2.4 2.4 0 0 1 1.704.706l3.588 3.588A2.4 2.4 0 0 1 20 8v12a2 2 0 0 1-2 2z",
            "M14 2v5a1 1 0 0 0 1 1h5",
        )
    }

    val FileCode: ImageVector by lazy {
        lucide(
            "FileCode",
            "M6 22a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h8a2.4 2.4 0 0 1 1.704.706l3.588 3.588A2.4 2.4 0 0 1 20 8v12a2 2 0 0 1-2 2z",
            "M14 2v5a1 1 0 0 0 1 1h5",
            "M10 12.5 8 15l2 2.5",
            "m14 12.5 2 2.5-2 2.5",
        )
    }

    val FilePlay: ImageVector by lazy {
        lucide(
            "FilePlay",
            "M6 22a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h8a2.4 2.4 0 0 1 1.704.706l3.588 3.588A2.4 2.4 0 0 1 20 8v12a2 2 0 0 1-2 2z",
            "M14 2v5a1 1 0 0 0 1 1h5",
            "M15.033 13.44a.647.647 0 0 1 0 1.12l-4.065 2.352a.645.645 0 0 1-.968-.56v-4.704a.645.645 0 0 1 .967-.56z",
        )
    }

    val ListView: ImageVector by lazy {
        lucide(
            "List",
            "M3 5h.01",
            "M3 12h.01",
            "M3 19h.01",
            "M8 5h13",
            "M8 12h13",
            "M8 19h13",
        )
    }

    val FileUp: ImageVector by lazy {
        lucide(
            "FileUp",
            "M6 22a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h8a2.4 2.4 0 0 1 1.704.706l3.588 3.588A2.4 2.4 0 0 1 20 8v12a2 2 0 0 1-2 2z",
            "M14 2v5a1 1 0 0 0 1 1h5",
            "M12 12v6",
            "m15 15-3-3-3 3",
        )
    }

    val Folder: ImageVector by lazy {
        lucide(
            "Folder",
            "M20 20a2 2 0 0 0 2-2V8a2 2 0 0 0-2-2h-7.9a2 2 0 0 1-1.69-.9L9.6 3.9A2 2 0 0 0 7.93 3H4a2 2 0 0 0-2 2v13a2 2 0 0 0 2 2Z",
        )
    }

    val FolderPlus: ImageVector by lazy {
        lucide(
            "FolderPlus",
            "M12 10v6",
            "M9 13h6",
            "M20 20a2 2 0 0 0 2-2V8a2 2 0 0 0-2-2h-7.9a2 2 0 0 1-1.69-.9L9.6 3.9A2 2 0 0 0 7.93 3H4a2 2 0 0 0-2 2v13a2 2 0 0 0 2 2Z",
        )
    }

    val Gauge: ImageVector by lazy {
        lucide(
            "Gauge",
            "m12 14 4-4",
            "M3.34 19a10 10 0 1 1 17.32 0",
        )
    }

    val Gift: ImageVector by lazy {
        lucide(
            "Gift",
            "M12 7v14",
            "M20 11v8a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2v-8",
            "M7.5 7a1 1 0 0 1 0-5A4.8 8 0 0 1 12 7a4.8 8 0 0 1 4.5-5 1 1 0 0 1 0 5",
            "M4 7h16a1 1 0 0 1 1 1v2a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V8a1 1 0 0 1 1-1z",
        )
    }

    val GitBranch: ImageVector by lazy {
        lucide(
            "GitBranch",
            "M6 3v12",
            "M15 6a3 3 0 1 0 6 0a3 3 0 1 0 -6 0",
            "M3 18a3 3 0 1 0 6 0a3 3 0 1 0 -6 0",
            "M18 9a9 9 0 0 1-9 9",
        )
    }

    val GitPullRequest: ImageVector by lazy {
        lucide(
            "GitPullRequest",
            "M15 18a3 3 0 1 0 6 0a3 3 0 1 0 -6 0",
            "M3 6a3 3 0 1 0 6 0a3 3 0 1 0 -6 0",
            "M13 6h3a2 2 0 0 1 2 2v7",
            "M6 9L6 21",
        )
    }

    val Repeat: ImageVector by lazy {
        lucide(
            "Repeat",
            "m17 2 4 4-4 4",
            "M3 11v-1a4 4 0 0 1 4-4h14",
            "m7 22-4-4 4-4",
            "M21 13v1a4 4 0 0 1-4 4H3",
        )
    }

    val Globe: ImageVector by lazy {
        lucide(
            "Globe",
            "M2 12a10 10 0 1 0 20 0a10 10 0 1 0 -20 0",
            "M12 2a14.5 14.5 0 0 0 0 20 14.5 14.5 0 0 0 0-20",
            "M2 12h20",
        )
    }

    val Hash: ImageVector by lazy {
        lucide(
            "Hash",
            "M4 9L20 9",
            "M4 15L20 15",
            "M10 3L8 21",
            "M16 3L14 21",
        )
    }

    val History: ImageVector by lazy {
        lucide(
            "History",
            "M3 12a9 9 0 1 0 9-9 9.75 9.75 0 0 0-6.74 2.74L3 8",
            "M3 3v5h5",
            "M12 7v5l4 2",
        )
    }

    val Images: ImageVector by lazy {
        lucide(
            "Images",
            "m22 11-1.296-1.296a2.4 2.4 0 0 0-3.408 0L11 16",
            "M4 8a2 2 0 0 0-2 2v10a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2",
            "M12 7a1 1 0 1 0 2 0a1 1 0 1 0 -2 0",
            "M10 2h10a2 2 0 0 1 2 2v10a2 2 0 0 1 -2 2h-10a2 2 0 0 1 -2 -2v-10a2 2 0 0 1 2 -2Z",
        )
    }

    val Image: ImageVector by lazy {
        lucide(
            "Image",
            "M5 3h14a2 2 0 0 1 2 2v14a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-14a2 2 0 0 1 2 -2Z",
            "M7 9a2 2 0 1 0 4 0a2 2 0 1 0 -4 0",
            "m21 15-3.086-3.086a2 2 0 0 0-2.828 0L6 21",
        )
    }

    val Import: ImageVector by lazy {
        lucide(
            "Import",
            "M12 3v12",
            "m8 11 4 4 4-4",
            "M8 5H4a2 2 0 0 0-2 2v10a2 2 0 0 0 2 2h16a2 2 0 0 0 2-2V7a2 2 0 0 0-2-2h-4",
        )
    }

    val Inbox: ImageVector by lazy {
        lucide(
            "Inbox",
            "M22 12L16 12L14 15L10 15L8 12L2 12",
            "M5.45 5.11 2 12v6a2 2 0 0 0 2 2h16a2 2 0 0 0 2-2v-6l-3.45-6.89A2 2 0 0 0 16.76 4H7.24a2 2 0 0 0-1.79 1.11z",
        )
    }

    val Fingerprint: ImageVector by lazy {
        lucide(
            "Fingerprint",
            "M12 10a2 2 0 0 0-2 2c0 1.02-.1 2.51-.26 4",
            "M14 13.12c0 2.38 0 6.38-1 8.88",
            "M17.29 21.02c.12-.6.43-2.3.5-3.02",
            "M2 12a10 10 0 0 1 18-6",
            "M2 16h.01",
            "M21.8 16c.2-2 .131-5.354 0-6",
            "M5 19.5C5.5 18 6 15 6 12a6 6 0 0 1 .34-2",
            "M8.65 22c.21-.66.45-1.32.57-2",
            "M9 6.8a6 6 0 0 1 9 5.2v2",
        )
    }

    val Info: ImageVector by lazy {
        lucide(
            "Info",
            "M2 12a10 10 0 1 0 20 0a10 10 0 1 0 -20 0",
            "M12 16L12 12",
            "M12 8L12.01 8",
        )
    }

    val Key: ImageVector by lazy {
        lucide(
            "Key",
            "m2 21 9.6-9.6",
            "m7.5 15.5 2.3 2.3a1 1 0 0 1 0 1.4l-2.1 2.1a1 1 0 0 1-1.4 0L4 19",
            "M10 7.5a5.5 5.5 0 1 0 11 0a5.5 5.5 0 1 0 -11 0",
        )
    }

    /** Something waits for the person. The triangle and the circle with "!" mean that something failed. */
    val Hand: ImageVector by lazy {
        lucide(
            "Hand",
            "M18 11V6a2 2 0 0 0-2-2a2 2 0 0 0-2 2",
            "M14 10V4a2 2 0 0 0-2-2a2 2 0 0 0-2 2v2",
            "M10 10.5V6a2 2 0 0 0-2-2a2 2 0 0 0-2 2v8",
            "M18 8a2 2 0 1 1 4 0v6a8 8 0 0 1-8 8h-2c-2.8 0-4.5-.86-5.99-2.34l-3.6-3.6a2 2 0 0 1 2.83-2.82L7 15",
        )
    }

    val KeyRound: ImageVector by lazy {
        lucide(
            "KeyRound",
            "M2.586 17.414A2 2 0 0 0 2 18.828V21a1 1 0 0 0 1 1h3a1 1 0 0 0 1-1v-1a1 1 0 0 1 1-1h1a1 1 0 0 0 1-1v-1a1 1 0 0 1 1-1h.172a2 2 0 0 0 1.414-.586l.814-.814a6.5 6.5 0 1 0-4-4z",
            "M16 7.5a.5 .5 0 1 0 1 0a.5 .5 0 1 0 -1 0",
        )
    }

    val Keyboard: ImageVector by lazy {
        lucide(
            "Keyboard",
            "M4 4h16a2 2 0 0 1 2 2v12a2 2 0 0 1 -2 2h-16a2 2 0 0 1 -2 -2v-12a2 2 0 0 1 2 -2Z",
            "M6 8h.01", "M10 8h.01", "M14 8h.01", "M18 8h.01",
            "M8 12h.01", "M12 12h.01", "M16 12h.01",
            "M7 16h10",
        )
    }

    val Languages: ImageVector by lazy {
        lucide(
            "Languages",
            "m5 8 6 6",
            "m4 14 6-6 2-3",
            "M2 5h12",
            "M7 2h1",
            "m22 22-5-10-5 10",
            "M14 18h6",
        )
    }

    val Layers: ImageVector by lazy {
        lucide(
            "Layers",
            "M12.83 2.18a2 2 0 0 0-1.66 0L2.6 6.08a1 1 0 0 0 0 1.83l8.58 3.91a2 2 0 0 0 1.66 0l8.58-3.9a1 1 0 0 0 0-1.83z",
            "M2 12a1 1 0 0 0 .58.91l8.6 3.91a2 2 0 0 0 1.65 0l8.58-3.9A1 1 0 0 0 22 12",
            "M2 17a1 1 0 0 0 .58.91l8.6 3.91a2 2 0 0 0 1.65 0l8.58-3.9A1 1 0 0 0 22 17",
        )
    }

    val LayoutGrid: ImageVector by lazy {
        lucide(
            "LayoutGrid",
            "M4 3h5a1 1 0 0 1 1 1v5a1 1 0 0 1 -1 1h-5a1 1 0 0 1 -1 -1v-5a1 1 0 0 1 1 -1Z",
            "M15 3h5a1 1 0 0 1 1 1v5a1 1 0 0 1 -1 1h-5a1 1 0 0 1 -1 -1v-5a1 1 0 0 1 1 -1Z",
            "M15 14h5a1 1 0 0 1 1 1v5a1 1 0 0 1 -1 1h-5a1 1 0 0 1 -1 -1v-5a1 1 0 0 1 1 -1Z",
            "M4 14h5a1 1 0 0 1 1 1v5a1 1 0 0 1 -1 1h-5a1 1 0 0 1 -1 -1v-5a1 1 0 0 1 1 -1Z",
        )
    }

    val LayoutTemplate: ImageVector by lazy {
        lucide(
            "LayoutTemplate",
            "M4 3h16a1 1 0 0 1 1 1v5a1 1 0 0 1 -1 1h-16a1 1 0 0 1 -1 -1v-5a1 1 0 0 1 1 -1Z",
            "M4 14h7a1 1 0 0 1 1 1v5a1 1 0 0 1 -1 1h-7a1 1 0 0 1 -1 -1v-5a1 1 0 0 1 1 -1Z",
            "M17 14h3a1 1 0 0 1 1 1v5a1 1 0 0 1 -1 1h-3a1 1 0 0 1 -1 -1v-5a1 1 0 0 1 1 -1Z",
        )
    }

    val Lock: ImageVector by lazy {
        lucide(
            "Lock",
            "M5 11h14a2 2 0 0 1 2 2v7a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-7a2 2 0 0 1 2 -2Z",
            "M7 11V7a5 5 0 0 1 10 0v4",
        )
    }

    val LogOut: ImageVector by lazy {
        lucide(
            "LogOut",
            "m16 17 5-5-5-5",
            "M21 12H9",
            "M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4",
        )
    }

    val Mail: ImageVector by lazy {
        lucide(
            "Mail",
            "m22 7-8.991 5.727a2 2 0 0 1-2.009 0L2 7",
            "M4 4h16a2 2 0 0 1 2 2v12a2 2 0 0 1 -2 2h-16a2 2 0 0 1 -2 -2v-12a2 2 0 0 1 2 -2Z",
        )
    }

    val MailOpen: ImageVector by lazy {
        lucide(
            "MailOpen",
            "M21.2 8.4c.5.38.8.97.8 1.6v10a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V10a2 2 0 0 1 .8-1.6l8-6a2 2 0 0 1 2.4 0l8 6Z",
            "m22 10-8.97 5.7a1.94 1.94 0 0 1-2.06 0L2 10",
        )
    }

    val Maximize: ImageVector by lazy {
        lucide(
            "Maximize",
            "M8 3H5a2 2 0 0 0-2 2v3",
            "M21 8V5a2 2 0 0 0-2-2h-3",
            "M3 16v3a2 2 0 0 0 2 2h3",
            "M16 21h3a2 2 0 0 0 2-2v-3",
        )
    }

    val Menu: ImageVector by lazy {
        lucide(
            "Menu",
            "M4 5h16",
            "M4 12h16",
            "M4 19h16",
        )
    }

    val MessageCirclePlus: ImageVector by lazy {
        lucide(
            "MessageCirclePlus",
            "M2.992 16.342a2 2 0 0 1 .094 1.167l-1.065 3.29a1 1 0 0 0 1.236 1.168l3.413-.998a2 2 0 0 1 1.099.092 10 10 0 1 0-4.777-4.719",
            "M8 12h8",
            "M12 8v8",
        )
    }

    val MessageSquare: ImageVector by lazy {
        lucide(
            "MessageSquare",
            "M22 17a2 2 0 0 1-2 2H6.828a2 2 0 0 0-1.414.586l-2.202 2.202A.71.71 0 0 1 2 21.286V5a2 2 0 0 1 2-2h16a2 2 0 0 1 2 2z",
        )
    }

    val Mic: ImageVector by lazy {
        lucide(
            "Mic",
            "M12 19v3",
            "M19 10v2a7 7 0 0 1-14 0v-2",
            "M12 2h0a3 3 0 0 1 3 3v7a3 3 0 0 1 -3 3h-0a3 3 0 0 1 -3 -3v-7a3 3 0 0 1 3 -3Z",
        )
    }

    val MicOff: ImageVector by lazy {
        lucide(
            "MicOff",
            "M12 19v3",
            "M15 9.34V5a3 3 0 0 0-5.68-1.33",
            "M16.95 16.95A7 7 0 0 1 5 12v-2",
            "M18.89 13.23A7 7 0 0 0 19 12v-2",
            "m2 2 20 20",
            "M9 9v3a3 3 0 0 0 5.12 2.12",
        )
    }

    val Captions: ImageVector by lazy {
        lucide(
            "Captions",
            "M5 5h14a2 2 0 0 1 2 2v10a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-10a2 2 0 0 1 2 -2Z",
            "M7 15h4M15 15h2M7 11h2M13 11h4",
        )
    }

    /** Two arrows that meet: what is large becomes small. */
    val MinimizeCall: ImageVector by lazy { lucide("MinimizeCall", "m14 10 7-7", "M20 10h-6V4", "m3 21 7-7", "M4 14h6v6") }

    val Minimize: ImageVector by lazy {
        lucide(
            "Minimize",
            "M8 3v3a2 2 0 0 1-2 2H3",
            "M21 8h-3a2 2 0 0 1-2-2V3",
            "M3 16h3a2 2 0 0 1 2 2v3",
            "M16 21v-3a2 2 0 0 1 2-2h3",
        )
    }

    val Monitor: ImageVector by lazy {
        lucide(
            "Monitor",
            "M4 3h16a2 2 0 0 1 2 2v10a2 2 0 0 1 -2 2h-16a2 2 0 0 1 -2 -2v-10a2 2 0 0 1 2 -2Z",
            "M8 21L16 21",
            "M12 17L12 21",
        )
    }

    val Moon: ImageVector by lazy {
        lucide(
            "Moon",
            "M20.985 12.486a9 9 0 1 1-9.473-9.472c.405-.022.617.46.402.803a6 6 0 0 0 8.268 8.268c.344-.215.825-.004.803.401",
        )
    }

    val PanelLeft: ImageVector by lazy {
        lucide(
            "PanelLeft",
            "M5 3h14a2 2 0 0 1 2 2v14a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-14a2 2 0 0 1 2 -2Z",
            "M9 3v18",
        )
    }

    val PanelRight: ImageVector by lazy {
        lucide(
            "PanelRight",
            "M5 3h14a2 2 0 0 1 2 2v14a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-14a2 2 0 0 1 2 -2Z",
            "M15 3v18",
        )
    }

    val Paperclip: ImageVector by lazy {
        lucide(
            "Paperclip",
            "m16 6-8.414 8.586a2 2 0 0 0 2.829 2.829l8.414-8.586a4 4 0 1 0-5.657-5.657l-8.379 8.551a6 6 0 1 0 8.485 8.485l8.379-8.551",
        )
    }

    val Palette: ImageVector by lazy {
        lucide(
            "Palette",
            "M12 22a1 1 0 0 1 0-20 10 9 0 0 1 10 9 5 5 0 0 1-5 5h-2.25a1.75 1.75 0 0 0-1.4 2.8l.3.4a1.75 1.75 0 0 1-1.4 2.8z",
            "M13 6.5a.5 .5 0 1 0 1 0a.5 .5 0 1 0 -1 0",
            "M17 10.5a.5 .5 0 1 0 1 0a.5 .5 0 1 0 -1 0",
            "M6 12.5a.5 .5 0 1 0 1 0a.5 .5 0 1 0 -1 0",
            "M8 7.5a.5 .5 0 1 0 1 0a.5 .5 0 1 0 -1 0",
        )
    }

    val MousePointer: ImageVector by lazy {
        lucide(
            "MousePointer",
            "M4.037 4.688a0.495 0.495 0 0 1 0.651 -0.651l16 6.5a0.5 0.5 0 0 1 -0.063 0.947l-6.124 1.58a2 2 0 0 0 -1.438 1.435l-1.579 6.126a0.5 0.5 0 0 1 -0.947 0.063Z",
        )
    }

    val Pause: ImageVector by lazy {
        lucide(
            "Pause",
            "M15 3h3a1 1 0 0 1 1 1v16a1 1 0 0 1 -1 1h-3a1 1 0 0 1 -1 -1v-16a1 1 0 0 1 1 -1Z",
            "M6 3h3a1 1 0 0 1 1 1v16a1 1 0 0 1 -1 1h-3a1 1 0 0 1 -1 -1v-16a1 1 0 0 1 1 -1Z",
        )
    }

    val Pencil: ImageVector by lazy {
        lucide(
            "Pencil",
            "M21.174 6.812a1 1 0 0 0-3.986-3.987L3.842 16.174a2 2 0 0 0-.5.83l-1.321 4.352a.5.5 0 0 0 .623.622l4.353-1.32a2 2 0 0 0 .83-.497z",
            "m15 5 4 4",
        )
    }

    val Pin: ImageVector by lazy {
        lucide(
            "Pin",
            "M12 17v5",
            "M9 10.76a2 2 0 0 1-1.11 1.79l-1.78.9A2 2 0 0 0 5 15.24V16a1 1 0 0 0 1 1h12a1 1 0 0 0 1-1v-.76a2 2 0 0 0-1.11-1.79l-1.78-.9A2 2 0 0 1 15 10.76V7a1 1 0 0 1 1-1 2 2 0 0 0 0-4H8a2 2 0 0 0 0 4 1 1 0 0 1 1 1z",
        )
    }

    val Play: ImageVector by lazy {
        lucide(
            "Play",
            "M5 5a2 2 0 0 1 3.008-1.728l11.997 6.998a2 2 0 0 1 .003 3.458l-12 7A2 2 0 0 1 5 19z",
        )
    }

    val Plug: ImageVector by lazy {
        lucide(
            "Plug",
            "M12 22v-5",
            "M15 8V2",
            "M17 8a1 1 0 0 1 1 1v4a4 4 0 0 1-4 4h-4a4 4 0 0 1-4-4V9a1 1 0 0 1 1-1z",
            "M9 8V2",
        )
    }

    val Plus: ImageVector by lazy {
        lucide(
            "Plus",
            "M5 12h14",
            "M12 5v14",
        )
    }

    val RefreshCw: ImageVector by lazy {
        lucide(
            "RefreshCw",
            "M3 12a9 9 0 0 1 9-9 9.75 9.75 0 0 1 6.74 2.74L21 8",
            "M21 3v5h-5",
            "M21 12a9 9 0 0 1-9 9 9.75 9.75 0 0 1-6.74-2.74L3 16",
            "M8 16H3v5",
        )
    }

    /** Lucide quote: two closing quote marks, on a quoted passage. */
    val Printer: ImageVector by lazy {
        lucide(
            "Printer",
            "M6 18H4a2 2 0 0 1-2-2v-5a2 2 0 0 1 2-2h16a2 2 0 0 1 2 2v5a2 2 0 0 1-2 2h-2",
            "M6 9V3a1 1 0 0 1 1-1h10a1 1 0 0 1 1 1v6",
            "M7 14h10a1 1 0 0 1 1 1v6a1 1 0 0 1 -1 1h-10a1 1 0 0 1 -1 -1v-6a1 1 0 0 1 1 -1Z",
        )
    }

    val Quote: ImageVector by lazy {
        lucide(
            "Quote",
            "M16 3a2 2 0 0 0-2 2v6a2 2 0 0 0 2 2 1 1 0 0 1 1 1v1a2 2 0 0 1-2 2 1 1 0 0 0-1 1v2a1 1 0 0 0 1 1 6 6 0 0 0 6-6V5a2 2 0 0 0-2-2z",
            "M5 3a2 2 0 0 0-2 2v6a2 2 0 0 0 2 2 1 1 0 0 1 1 1v1a2 2 0 0 1-2 2 1 1 0 0 0-1 1v2a1 1 0 0 0 1 1 6 6 0 0 0 6-6V5a2 2 0 0 0-2-2z",
        )
    }

    val Reply: ImageVector by lazy {
        lucide(
            "Reply",
            "M20 18v-2a4 4 0 0 0-4-4H4",
            "m9 17-5-5 5-5",
        )
    }

    val RotateCcw: ImageVector by lazy {
        lucide(
            "RotateCcw",
            "M3 12a9 9 0 1 0 9-9 9.75 9.75 0 0 0-6.74 2.74L3 8",
            "M3 3v5h5",
        )
    }

    val ScrollText: ImageVector by lazy {
        lucide(
            "ScrollText",
            "M15 12h-5",
            "M15 8h-5",
            "M19 17V5a2 2 0 0 0-2-2H4",
            "M8 21h12a2 2 0 0 0 2-2v-1a1 1 0 0 0-1-1H11a1 1 0 0 0-1 1v1a2 2 0 1 1-4 0V5a2 2 0 1 0-4 0v2a1 1 0 0 0 1 1h3",
        )
    }

    val Search: ImageVector by lazy {
        lucide(
            "Search",
            "m21 21-4.34-4.34",
            "M3 11a8 8 0 1 0 16 0a8 8 0 1 0 -16 0",
        )
    }

    val SearchX: ImageVector by lazy {
        lucide(
            "SearchX",
            "m13.5 8.5-5 5",
            "m8.5 8.5 5 5",
            "M3 11a8 8 0 1 0 16 0a8 8 0 1 0 -16 0",
            "m21 21-4.3-4.3",
        )
    }

    val Settings: ImageVector by lazy {
        lucide(
            "Settings",
            "M9.671 4.136a2.34 2.34 0 0 1 4.659 0 2.34 2.34 0 0 0 3.319 1.915 2.34 2.34 0 0 1 2.33 4.033 2.34 2.34 0 0 0 0 3.831 2.34 2.34 0 0 1-2.33 4.033 2.34 2.34 0 0 0-3.319 1.915 2.34 2.34 0 0 1-4.659 0 2.34 2.34 0 0 0-3.32-1.915 2.34 2.34 0 0 1-2.33-4.033 2.34 2.34 0 0 0 0-3.831A2.34 2.34 0 0 1 6.35 6.051a2.34 2.34 0 0 0 3.319-1.915",
            "M9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0",
        )
    }

    val Share: ImageVector by lazy {
        lucide(
            "Share",
            "M12 2v13",
            "m16 6-4-4-4 4",
            "M4 12v8a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-8",
        )
    }

    val Shield: ImageVector by lazy {
        lucide(
            "Shield",
            "M20 13c0 5-3.5 7.5-7.66 8.95a1 1 0 0 1-.67-.01C7.5 20.5 4 18 4 13V6a1 1 0 0 1 1-1c2 0 4.5-1.2 6.24-2.72a1.17 1.17 0 0 1 1.52 0C14.51 3.81 17 5 19 5a1 1 0 0 1 1 1z",
        )
    }

    val ShieldCheck: ImageVector by lazy {
        lucide(
            "ShieldCheck",
            "M20 13c0 5-3.5 7.5-7.66 8.95a1 1 0 0 1-.67-.01C7.5 20.5 4 18 4 13V6a1 1 0 0 1 1-1c2 0 4.5-1.2 6.24-2.72a1.17 1.17 0 0 1 1.52 0C14.51 3.81 17 5 19 5a1 1 0 0 1 1 1z",
            "m9 12 2 2 4-4",
        )
    }

    val SlidersHorizontal: ImageVector by lazy {
        lucide(
            "SlidersHorizontal",
            "M10 5H3",
            "M12 19H3",
            "M14 3v4",
            "M16 17v4",
            "M21 12h-9",
            "M21 19h-5",
            "M21 5h-7",
            "M8 10v4",
            "M8 12H3",
        )
    }

    val Smartphone: ImageVector by lazy {
        lucide(
            "Smartphone",
            "M7 2h10a2 2 0 0 1 2 2v16a2 2 0 0 1 -2 2h-10a2 2 0 0 1 -2 -2v-16a2 2 0 0 1 2 -2Z",
            "M12 18h.01",
        )
    }

    val Smile: ImageVector by lazy {
        lucide(
            "Smile",
            "M15 10V9",
            "M16.472 15a6 6 0 01-8.943 0",
            "M9 10V9",
            "M2 12a10 10 0 1 0 20 0a10 10 0 1 0 -20 0",
        )
    }

    val Sparkle: ImageVector by lazy {
        lucide(
            "Sparkle",
            "M11.017 2.814a1 1 0 0 1 1.966 0l1.051 5.558a2 2 0 0 0 1.594 1.594l5.558 1.051a1 1 0 0 1 0 1.966l-5.558 1.051a2 2 0 0 0-1.594 1.594l-1.051 5.558a1 1 0 0 1-1.966 0l-1.051-5.558a2 2 0 0 0-1.594-1.594l-5.558-1.051a1 1 0 0 1 0-1.966l5.558-1.051a2 2 0 0 0 1.594-1.594z",
        )
    }

    val Sparkles: ImageVector by lazy {
        lucide(
            "Sparkles",
            "M11.017 2.814a1 1 0 0 1 1.966 0l1.051 5.558a2 2 0 0 0 1.594 1.594l5.558 1.051a1 1 0 0 1 0 1.966l-5.558 1.051a2 2 0 0 0-1.594 1.594l-1.051 5.558a1 1 0 0 1-1.966 0l-1.051-5.558a2 2 0 0 0-1.594-1.594l-5.558-1.051a1 1 0 0 1 0-1.966l5.558-1.051a2 2 0 0 0 1.594-1.594z",
            "M20 2v4",
            "M22 4h-4",
            "M2 20a2 2 0 1 0 4 0a2 2 0 1 0 -4 0",
        )
    }

    val Square: ImageVector by lazy {
        lucide(
            "Square",
            "M5 3h14a2 2 0 0 1 2 2v14a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-14a2 2 0 0 1 2 -2Z",
        )
    }

    val SquarePen: ImageVector by lazy {
        lucide(
            "SquarePen",
            "M12 3H5a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2v-7",
            "M18.375 2.625a1 1 0 0 1 3 3l-9.013 9.014a2 2 0 0 1-.853.505l-2.873.84a.5.5 0 0 1-.62-.62l.84-2.873a2 2 0 0 1 .506-.852z",
        )
    }

    val Sun: ImageVector by lazy {
        lucide(
            "Sun",
            "M8 12a4 4 0 1 0 8 0a4 4 0 1 0 -8 0",
            "M12 2v2",
            "M12 20v2",
            "m4.93 4.93 1.41 1.41",
            "m17.66 17.66 1.41 1.41",
            "M2 12h2",
            "M20 12h2",
            "m6.34 17.66-1.41 1.41",
            "m19.07 4.93-1.41 1.41",
        )
    }

    val Telescope: ImageVector by lazy {
        lucide(
            "Telescope",
            "m10.065 12.493-6.18 1.318a.934.934 0 0 1-1.108-.702l-.537-2.15a1.07 1.07 0 0 1 .691-1.265l13.504-4.44",
            "m13.56 11.747 4.332-.924",
            "m16 21-3.105-6.21",
            "M16.485 5.94a2 2 0 0 1 1.455-2.425l1.09-.272a1 1 0 0 1 1.212.727l1.515 6.06a1 1 0 0 1-.727 1.213l-1.09.272a2 2 0 0 1-2.425-1.455z",
            "m6.158 8.633 1.114 4.456",
            "m8 21 3.105-6.21",
            "M10 13a2 2 0 1 0 4 0a2 2 0 1 0 -4 0",
        )
    }

    val Terminal: ImageVector by lazy {
        lucide(
            "Terminal",
            "M12 19h8",
            "m4 17 6-6-6-6",
        )
    }

    val TextSelect: ImageVector by lazy {
        lucide(
            "TextSelect",
            "M14 21h1",
            "M14 3h1",
            "M19 3a2 2 0 0 1 2 2",
            "M21 14v1",
            "M21 19a2 2 0 0 1-2 2",
            "M21 9v1",
            "M3 14v1",
            "M3 9v1",
            "M5 21a2 2 0 0 1-2-2",
            "M5 3a2 2 0 0 0-2 2",
            "M7 12h10",
            "M7 16h6",
            "M7 8h8",
            "M9 21h1",
            "M9 3h1",
        )
    }

    val Trash2: ImageVector by lazy {
        lucide(
            "Trash2",
            "M10 11v6",
            "M14 11v6",
            "M19 6v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V6",
            "M3 6h18",
            "M8 6V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2",
        )
    }

    val TriangleAlert: ImageVector by lazy {
        lucide(
            "TriangleAlert",
            "m21.73 18-8-14a2 2 0 0 0-3.48 0l-8 14A2 2 0 0 0 4 21h16a2 2 0 0 0 1.73-3",
            "M12 9v4",
            "M12 17h.01",
        )
    }

    val UserRound: ImageVector by lazy {
        lucide(
            "UserRound",
            "M7 8a5 5 0 1 0 10 0a5 5 0 1 0 -10 0",
            "M20 21a8 8 0 0 0-16 0",
        )
    }

    val Undo2: ImageVector by lazy {
        lucide(
            "Undo2",
            "M9 14 4 9l5-5",
            "M4 9h10.5a5.5 5.5 0 0 1 5.5 5.5a5.5 5.5 0 0 1-5.5 5.5H11",
        )
    }

    val UserRoundPlus: ImageVector by lazy {
        lucide(
            "UserRoundPlus",
            "M2 21a8 8 0 0 1 13.292-6",
            "M5 8a5 5 0 1 0 10 0a5 5 0 1 0 -10 0",
            "M19 16v6",
            "M22 19h-6",
        )
    }

    val Users: ImageVector by lazy {
        lucide(
            "Users",
            "M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2",
            "M16 3.128a4 4 0 0 1 0 7.744",
            "M22 21v-2a4 4 0 0 0-3-3.87",
            "M5 7a4 4 0 1 0 8 0a4 4 0 1 0 -8 0",
        )
    }

    val User: ImageVector by lazy {
        lucide(
            "User",
            "M19 21v-2a4 4 0 0 0-4-4H9a4 4 0 0 0-4 4v2",
            "M8 7a4 4 0 1 0 8 0a4 4 0 1 0 -8 0",
        )
    }

    val Volume: ImageVector by lazy {
        lucide(
            "Volume",
            "M11 4.702a.705.705 0 0 0-1.203-.498L6.413 7.587A1.4 1.4 0 0 1 5.416 8H3a1 1 0 0 0-1 1v6a1 1 0 0 0 1 1h2.416a1.4 1.4 0 0 1 .997.413l3.383 3.384A.705.705 0 0 0 11 19.298z",
            "M16 9a5 5 0 0 1 0 6",
            "M19.364 18.364a9 9 0 0 0 0-12.728",
        )
    }

    val VolumeOff: ImageVector by lazy {
        lucide(
            "VolumeOff",
            "M11 4.702a.7.7 0 0 0-1.203-.498L6.413 7.587A1.4 1.4 0 0 1 5.416 8H3a1 1 0 0 0-1 1v6a1 1 0 0 0 1 1h2.416a1.4 1.4 0 0 1 .997.413l3.383 3.384A.7.7 0 0 0 11 19.298z",
            "m16.5 14.5 5-5",
            "m16.5 9.5 5 5",
        )
    }

    val WifiOff: ImageVector by lazy {
        lucide(
            "WifiOff",
            "M12 20h.01",
            "M8.5 16.429a5 5 0 0 1 7 0",
            "M5 12.859a10 10 0 0 1 5.17-2.69",
            "M19 12.859a10 10 0 0 0-2.007-1.523",
            "M2 8.82a15 15 0 0 1 4.177-2.643",
            "M22 8.82a15 15 0 0 0-11.288-3.764",
            "m2 2 20 20",
        )
    }

    val Wrench: ImageVector by lazy {
        lucide(
            "Wrench",
            "M14.7 6.3a1 1 0 0 0 0 1.4l1.6 1.6a1 1 0 0 0 1.4 0l3.106-3.105c.32-.322.863-.22.983.218a6 6 0 0 1-8.259 7.057l-7.91 7.91a1 1 0 0 1-2.999-3l7.91-7.91a6 6 0 0 1 7.057-8.259c.438.12.54.662.219.984z",
        )
    }

    val X: ImageVector by lazy {
        lucide(
            "X",
            "M18 6 6 18",
            "m6 6 12 12",
        )
    }

    val ZoomIn: ImageVector by lazy {
        lucide(
            "ZoomIn",
            "M3 11a8 8 0 1 0 16 0a8 8 0 1 0 -16 0",
            "m21 21-4.35-4.35",
            "M11 8v6",
            "M8 11h6",
        )
    }

    val ZoomOut: ImageVector by lazy {
        lucide(
            "ZoomOut",
            "M3 11a8 8 0 1 0 16 0a8 8 0 1 0 -16 0",
            "m21 21-4.35-4.35",
            "M8 11h6",
        )
    }

    val PenLine: ImageVector by lazy {
        lucide(
            "PenLine",
            "M13 21h8",
            "M21.174 6.812a1 1 0 0 0-3.986-3.987L3.842 16.174a2 2 0 0 0-.5.83l-1.321 4.352a.5.5 0 0 0 .623.622l4.353-1.32a2 2 0 0 0 .83-.497z",
        )
    }

    val PinOff: ImageVector by lazy {
        lucide(
            "PinOff",
            "M12 17v5",
            "M15 9.34V7a1 1 0 0 1 1-1 2 2 0 0 0 0-4H7.89",
            "m2 2 20 20",
            "M9 9v1.76a2 2 0 0 1-1.11 1.79l-1.78.9A2 2 0 0 0 5 15.24V16a1 1 0 0 0 1 1h11",
        )
    }

    val Cloud: ImageVector by lazy {
        lucide("Cloud", "M17.5 19H9a7 7 0 1 1 6.71-9h1.79a4.5 4.5 0 1 1 0 9Z")
    }

    val CloudDownload: ImageVector by lazy {
        lucide(
            "CloudDownload",
            "M12 13v8l-4-4",
            "m12 21 4-4",
            "M4.393 15.269A7 7 0 1 1 15.71 8h1.79a4.5 4.5 0 0 1 2.436 8.284",
        )
    }

    val HardDrive: ImageVector by lazy {
        lucide(
            "HardDrive",
            "M10 16h.01",
            "M2.212 11.577a2 2 0 0 0-.212.896V18a2 2 0 0 0 2 2h16a2 2 0 0 0 2-2v-5.527a2 2 0 0 0-.212-.896L18.55 5.11A2 2 0 0 0 16.76 4H7.24a2 2 0 0 0-1.79 1.11z",
            "M21.946 12.013H2.054",
            "M6 16h.01",
        )
    }

    val SquareKanban: ImageVector by lazy {
        lucide(
            "SquareKanban",
            "M5 3h14a2 2 0 0 1 2 2v14a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-14a2 2 0 0 1 2 -2Z",
            "M8 7v7",
            "M12 7v4",
            "M16 7v9",
        )
    }

    val Kanban: ImageVector by lazy {
        lucide(
            "Kanban",
            "M5 3v14",
            "M12 3v8",
            "M19 3v18",
        )
    }

    val Table: ImageVector by lazy {
        lucide(
            "Table",
            "M3 9h18",
            "M9 3v18",
            "M5 3h14a2 2 0 0 1 2 2v14a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-14a2 2 0 0 1 2 -2Z",
        )
    }

    val Phone: ImageVector by lazy {
        lucide(
            "Phone",
            "M13.832 16.568a1 1 0 0 0 1.213-.303l.355-.465A2 2 0 0 1 17 15h3a2 2 0 0 1 2 2v3a2 2 0 0 1-2 2A18 18 0 0 1 2 4a2 2 0 0 1 2-2h3a2 2 0 0 1 2 2v3a2 2 0 0 1-.8 1.6l-.468.351a1 1 0 0 0-.292 1.233 14 14 0 0 0 6.392 6.384",
        )
    }

    val PhoneOff: ImageVector by lazy {
        lucide(
            "PhoneOff",
            "M10.1 13.9a14 14 0 0 0 3.732 2.668 1 1 0 0 0 1.213-.303l.355-.465A2 2 0 0 1 17 15h3a2 2 0 0 1 2 2v3a2 2 0 0 1-2 2 18 18 0 0 1-12.728-5.272",
            "M22 2 2 22",
            "M4.76 13.582A18 18 0 0 1 2 4a2 2 0 0 1 2-2h3a2 2 0 0 1 2 2v3a2 2 0 0 1-.8 1.6l-.468.351a1 1 0 0 0-.292 1.233 14 14 0 0 0 .244.473",
        )
    }

    val ListChecks: ImageVector by lazy {
        lucide(
            "ListChecks",
            "M13 5h8",
            "M13 12h8",
            "M13 19h8",
            "m3 17 2 2 4-4",
            "m3 7 2 2 4-4",
        )
    }

    val Receipt: ImageVector by lazy {
        lucide(
            "Receipt",
            "M12 17V7",
            "M16 8h-6a2 2 0 0 0 0 4h4a2 2 0 0 1 0 4H8",
            "M4 3a1 1 0 0 1 1-1 1.3 1.3 0 0 1 .7.2l.933.6a1.3 1.3 0 0 0 1.4 0l.934-.6a1.3 1.3 0 0 1 1.4 0l.933.6a1.3 1.3 0 0 0 1.4 0l.933-.6a1.3 1.3 0 0 1 1.4 0l.934.6a1.3 1.3 0 0 0 1.4 0l.933-.6A1.3 1.3 0 0 1 19 2a1 1 0 0 1 1 1v18a1 1 0 0 1-1 1 1.3 1.3 0 0 1-.7-.2l-.933-.6a1.3 1.3 0 0 0-1.4 0l-.934.6a1.3 1.3 0 0 1-1.4 0l-.933-.6a1.3 1.3 0 0 0-1.4 0l-.933.6a1.3 1.3 0 0 1-1.4 0l-.934-.6a1.3 1.3 0 0 0-1.4 0l-.933.6a1.3 1.3 0 0 1-.7.2 1 1 0 0 1-1-1z",
        )
    }

    val Grip: ImageVector by lazy {
        lucide(
            "Grip",
            "M8 12a1 1 0 1 0 2 0a1 1 0 1 0 -2 0",
            "M8 5a1 1 0 1 0 2 0a1 1 0 1 0 -2 0",
            "M8 19a1 1 0 1 0 2 0a1 1 0 1 0 -2 0",
            "M14 12a1 1 0 1 0 2 0a1 1 0 1 0 -2 0",
            "M14 5a1 1 0 1 0 2 0a1 1 0 1 0 -2 0",
            "M14 19a1 1 0 1 0 2 0a1 1 0 1 0 -2 0",
        )
    }

    val TypeLetters: ImageVector by lazy {
        lucide(
            "Type",
            "M12 4v16",
            "M4 7V5a1 1 0 0 1 1-1h14a1 1 0 0 1 1 1v2",
            "M9 20h6",
        )
    }

    val CircleDot: ImageVector by lazy {
        lucide(
            "CircleDot",
            "M11 12a1 1 0 1 0 2 0a1 1 0 1 0 -2 0",
            "M2 12a10 10 0 1 0 20 0a10 10 0 1 0 -20 0",
        )
    }

    val Megaphone: ImageVector by lazy {
        lucide(
            "Megaphone",
            "M11 6a13 13 0 0 0 8.4-2.8A1 1 0 0 1 21 4v12a1 1 0 0 1-1.6.8A13 13 0 0 0 11 14H5a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2z",
            "M6 14a12 12 0 0 0 2.4 7.2 2 2 0 0 0 3.2-2.4A8 8 0 0 1 10 14",
            "M8 6v8",
        )
    }

    val Truck: ImageVector by lazy {
        lucide(
            "Truck",
            "M14 18V6a2 2 0 0 0-2-2H4a2 2 0 0 0-2 2v11a1 1 0 0 0 1 1h2",
            "M15 18H9",
            "M19 18h2a1 1 0 0 0 1-1v-3.65a1 1 0 0 0-.22-.624l-3.48-4.35A1 1 0 0 0 17.52 8H14",
            "M15 18a2 2 0 1 0 4 0a2 2 0 1 0 -4 0",
            "M5 18a2 2 0 1 0 4 0a2 2 0 1 0 -4 0",
        )
    }

    val ToggleRight: ImageVector by lazy {
        lucide(
            "ToggleRight",
            "M12 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0",
            "M9 5h6a7 7 0 0 1 7 7v0a7 7 0 0 1 -7 7h-6a7 7 0 0 1 -7 -7v0a7 7 0 0 1 7 -7Z",
        )
    }

    val Laptop: ImageVector by lazy {
        lucide(
            "Laptop",
            "M18 5a2 2 0 0 1 2 2v8.526a2 2 0 0 0 .212.897l1.068 2.127a1 1 0 0 1-.9 1.45H3.62a1 1 0 0 1-.9-1.45l1.068-2.127A2 2 0 0 0 4 15.526V7a2 2 0 0 1 2-2z",
            "M20.054 15.987H3.946",
        )
    }

    val Star: ImageVector by lazy { lucide("Star", STAR) }

    /** The inside of [Star] without its outline, to lay under it in another colour. */
    val StarFill: ImageVector by lazy { lucide("StarFill", STAR, filled = true) }
}

private const val STAR =
    "M11.525 2.295a.53.53 0 0 1 .95 0l2.31 4.679a2.123 2.123 0 0 0 1.595 1.16l5.166.756a.53.53 0 0 1 .294.904l-3.736 3.638a2.123 2.123 0 0 0-.611 1.878l.882 5.14a.53.53 0 0 1-.771.56l-4.618-2.428a2.122 2.122 0 0 0-1.973 0L6.396 21.01a.53.53 0 0 1-.77-.56l.881-5.139a2.122 2.122 0 0 0-.611-1.879L2.16 9.795a.53.53 0 0 1 .294-.906l5.165-.755a2.122 2.122 0 0 0 1.597-1.16z"

private fun lucide(name: String, vararg paths: String, filled: Boolean = false): ImageVector {
    val builder = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    )
    for (d in paths) {
        builder.addPath(
            pathData = addPathNodes(d),
            fill = if (filled) SolidColor(Color.Black) else null,
            stroke = if (filled) null else SolidColor(Color.Black),
            strokeLineWidth = ICON_STROKE,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
    }
    return builder.build()
}
