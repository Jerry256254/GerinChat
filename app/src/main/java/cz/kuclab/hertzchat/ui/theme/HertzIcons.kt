package cz.kuclab.hertzchat.ui.theme

import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * The app's signature icons, drawn from open-source sets instead of
 * Material's defaults. Paths are byte-copies of the upstream SVGs (24dp
 * viewport), so they render exactly like the references.
 */
object HertzIcons {

    private fun strokeIcon(
        name: String,
        vararg paths: String,
        autoMirror: Boolean = false,
    ): ImageVector = ImageVector.Builder(
        name,
        24.dp,
        24.dp,
        24f,
        24f,
        autoMirror = autoMirror,
    ).apply {
        paths.forEach { data ->
            addPath(
                pathData = PathParser().parsePathString(data).toNodes(),
                fill = null,
                stroke = SolidColor(HertzScrim),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
    }.build()

    /** Exact 0.75 dp inset and 0.9375 scale used by the two supplied SVGs. */
    private fun suppliedStrokeIcon(name: String, path: String): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            addGroup(
                scaleX = 0.9375f,
                scaleY = 0.9375f,
                translationX = 0.75f,
                translationY = 0.75f,
            )
            addPath(
                pathData = PathParser().parsePathString(path).toNodes(),
                fill = null,
                stroke = SolidColor(HertzScrim),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()

    private fun fillIcon(name: String, vararg paths: String): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            paths.forEach { data ->
                addPath(
                    pathData = PathParser().parsePathString(data).toNodes(),
                    fill = SolidColor(HertzScrim),
                )
            }
        }.build()

    /** MynaUI `microphone-solid` (fill) - the voice record button. */
    val Mic: ImageVector by lazy {
        ImageVector.Builder("HertzMic", 24.dp, 24.dp, 24f, 24f).apply {
            addPath(
                pathData = PathParser().parsePathString(
                    "M12 2.25c-2.51 0-4.75 1.767-4.75 4.179v5.142c0 2.412 2.24 4.179 4.75 4.179s4.75-1.767 4.75-4.179V6.43c0-2.412-2.24-4.179-4.75-4.179",
                ).toNodes(),
                fill = SolidColor(HertzScrim),
            )
            addPath(
                pathData = PathParser().parsePathString(
                    "M5.75 11a.75.75 0 0 0-1.5 0a7.75 7.75 0 0 0 7 7.714v1.536H8a.75.75 0 0 0 0 1.5h8a.75.75 0 0 0 0-1.5h-3.25v-1.536a7.75 7.75 0 0 0 7-7.714a.75.75 0 0 0-1.5 0a6.25 6.25 0 1 1-12.5 0",
                ).toNodes(),
                fill = SolidColor(HertzScrim),
            )
        }.build()
    }

    /** Supplied `file-plus` SVG (2dp outline) - attachments in every composer. */
    val Attach: ImageVector by lazy {
        suppliedStrokeIcon(
            "HertzAttach",
            "M14 2H6C5.46957 2 4.96086 2.21072 4.58579 2.58579C4.21071 2.96086 4 3.46957 4 4V20C4 20.5304 4.21071 21.0391 4.58579 21.4142C4.96086 21.7893 5.46957 22 6 22H18C18.5304 22 19.0391 21.7893 19.4142 21.4142C19.7893 21.0391 20 20.5304 20 20V8M14 2C14.3166 1.99949 14.6301 2.06161 14.9225 2.18277C15.215 2.30394 15.4806 2.48176 15.704 2.706L19.292 6.294C19.5168 6.51751 19.6952 6.78335 19.8167 7.07616C19.9382 7.36898 20.0005 7.68297 20 8M14 2V7C14 7.26522 14.1054 7.51957 14.2929 7.70711C14.4804 7.89464 14.7348 8 15 8L20 8M9 15H15M12 18V12",
        )
    }

    /** Supplied `send` SVG (2dp outline) - the same paper plane in every composer. */
    val Send: ImageVector by lazy {
        suppliedStrokeIcon(
            "HertzSend",
            "M10.9136 13.0853C10.7225 12.8945 10.4947 12.7444 10.2441 12.6441L2.31405 9.46406C2.21937 9.42606 2.13857 9.36002 2.08251 9.27478C2.02644 9.18955 1.9978 9.0892 2.00041 8.98722C2.00302 8.88523 2.03677 8.78648 2.09712 8.70423C2.15747 8.62197 2.24155 8.56015 2.33805 8.52706L21.338 2.02706C21.4267 1.99505 21.5225 1.98894 21.6145 2.00945C21.7064 2.02995 21.7907 2.07622 21.8573 2.14283C21.9239 2.20945 21.9702 2.29366 21.9907 2.38561C22.0112 2.47756 22.0051 2.57345 21.973 2.66206L15.473 21.6621C15.44 21.7586 15.3781 21.8426 15.2959 21.903C15.2136 21.9633 15.1149 21.9971 15.0129 21.9997C14.9109 22.0023 14.8106 21.9737 14.7253 21.9176C14.6401 21.8615 14.574 21.7807 14.536 21.6861L11.356 13.7541C11.2552 13.5036 11.1047 13.2761 10.9136 13.0853ZM10.9136 13.0853L21.8541 2.14697",
        )
    }

    /**
     * IconPark `down` (2dp outline) - the scroll-to-bottom button. Upstream is
     * a 48dp canvas, halved here to the shared 24dp viewport.
     */
    val ScrollDown: ImageVector by lazy {
        ImageVector.Builder("HertzScrollDown", 24.dp, 24.dp, 24f, 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M18 9L12 15L6 9").toNodes(),
                fill = null,
                stroke = SolidColor(HertzScrim),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** Tabler `play` (2dp outline) - voice bubbles, previews, video overlay. */
    val Play: ImageVector by lazy {
        ImageVector.Builder("HertzPlay", 24.dp, 24.dp, 24f, 24f).apply {
            addPath(
                pathData = PathParser().parsePathString(
                    "M5 5v14a2 2 0 0 0 2.75 1.84L20 13.74a2 2 0 0 0 0-3.5L7.75 3.14A2 2 0 0 0 5 4.89",
                ).toNodes(),
                fill = null,
                stroke = SolidColor(HertzScrim),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /**
     * Tabler `pause` (2dp outline) - the playing state everywhere [Play] appears.
     * Upstream draws two `<rect rx=2>`; rects spelled out as rounded paths here.
     */
    val Pause: ImageVector by lazy {
        ImageVector.Builder("HertzPause", 24.dp, 24.dp, 24f, 24f).apply {
            listOf(
                "M6 4h2a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2z",
                "M16 4h2a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2h-2a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2z",
            ).forEach { data ->
                addPath(
                    pathData = PathParser().parsePathString(data).toNodes(),
                    fill = null,
                    stroke = SolidColor(HertzScrim),
                    strokeLineWidth = 2f,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()
    }

    /** Tabler `download` (2dp outline) - every save-to-device button on media. */
    val Download: ImageVector by lazy {
        ImageVector.Builder("HertzDownload", 24.dp, 24.dp, 24f, 24f).apply {
            addPath(
                pathData = PathParser().parsePathString(
                    "M4 17v2a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-2M7 11l5 5l5-5m-5-7v12",
                ).toNodes(),
                fill = null,
                stroke = SolidColor(HertzScrim),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** Shared navigation and action glyphs, all on the same 24 dp / 2 dp grid. */
    val Back: ImageVector by lazy {
        strokeIcon("HertzBack", "M5 12h14M5 12l6 6M5 12l6-6", autoMirror = true)
    }
    val MoreVert: ImageVector by lazy {
        fillIcon(
            "HertzMoreVert",
            "M12 5a1.5 1.5 0 1 0 0 3a1.5 1.5 0 0 0 0-3",
            "M12 10.5a1.5 1.5 0 1 0 0 3a1.5 1.5 0 0 0 0-3",
            "M12 16a1.5 1.5 0 1 0 0 3a1.5 1.5 0 0 0 0-3",
        )
    }
    val Close: ImageVector by lazy { strokeIcon("HertzClose", "M18 6L6 18M6 6l12 12") }
    val Stop: ImageVector by lazy {
        fillIcon("HertzStop", "M7 6h10a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2z")
    }
    val Check: ImageVector by lazy { strokeIcon("HertzCheck", "M5 12l4 4L19 6") }
    val ErrorOutline: ImageVector by lazy {
        strokeIcon("HertzErrorOutline", "M12 3a9 9 0 1 0 0 18a9 9 0 0 0 0-18M12 7v6M12 16v0.01")
    }
    val Block: ImageVector by lazy {
        strokeIcon(
            "HertzBlock",
            "M12 3a9 9 0 1 0 0 18a9 9 0 0 0 0-18",
            "M5.64 5.64l12.72 12.72",
        )
    }
    val ScrollUp: ImageVector by lazy { strokeIcon("HertzScrollUp", "M18 15l-6-6-6 6") }
    val ChevronLeft: ImageVector by lazy {
        strokeIcon("HertzChevronLeft", "M15 18l-6-6 6-6", autoMirror = true)
    }
    val ChevronRight: ImageVector by lazy {
        strokeIcon("HertzChevronRight", "M9 18l6-6-6-6", autoMirror = true)
    }
    val Delete: ImageVector by lazy {
        strokeIcon("HertzDelete", "M4 7h16M10 11v6M14 11v6M5 7l1 12a2 2 0 0 0 2 2h8a2 2 0 0 0 2-2l1-12M9 7V4h6v3")
    }
    val Copy: ImageVector by lazy { strokeIcon("HertzCopy", "M8 8h12v12H8zM4 16V4h12") }
    val Heart: ImageVector by lazy {
        fillIcon(
            "HertzHeart",
            "M12 21.35l-1.45-1.32C5.4 15.36 2 12.28 2 8.5C2 5.42 4.42 3 7.5 3c1.74 0 3.41.81 4.5 2.09C13.09 3.81 14.76 3 16.5 3C19.58 3 22 5.42 22 8.5c0 3.78-3.4 6.86-8.55 11.54L12 21.35z",
        )
    }
    val Camera: ImageVector by lazy {
        strokeIcon(
            "HertzCamera",
            "M5 7h4l2-2h2l2 2h4a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V9a2 2 0 0 1 2-2",
            "M12 17a4 4 0 1 0 0-8a4 4 0 0 0 0 8",
        )
    }

    /** Lucide `settings` (2dp outline) - the settings button. */
    val Settings: ImageVector by lazy {
        ImageVector.Builder("HertzSettings", 24.dp, 24.dp, 24f, 24f).apply {
            listOf(
                "M9.671 4.136a2.34 2.34 0 0 1 4.659 0 2.34 2.34 0 0 0 3.319 1.915 2.34 2.34 0 0 1 2.33 4.033 2.34 2.34 0 0 0 0 3.831 2.34 2.34 0 0 1-2.33 4.033 2.34 2.34 0 0 0-3.319 1.915 2.34 2.34 0 0 1-4.659 0 2.34 2.34 0 0 0-3.32-1.915 2.34 2.34 0 0 1-2.33-4.033 2.34 2.34 0 0 0 0-3.831A2.34 2.34 0 0 1 6.35 6.051a2.34 2.34 0 0 0 3.319-1.915",
                // The hub: Lucide's <circle cx="12" cy="12" r="3"/> as two arcs.
                "M9 12a3 3 0 1 1 6 0a3 3 0 1 1-6 0",
            ).forEach { data ->
                addPath(
                    pathData = PathParser().parsePathString(data).toNodes(),
                    fill = null,
                    stroke = SolidColor(HertzScrim),
                    strokeLineWidth = 2f,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()
    }

    /** Composer and profile glyphs, matching the Gerin web 24 dp outline set. */
    val Photos: ImageVector by lazy {
        strokeIcon(
            "HertzPhotos",
            "M5 4h14a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2z",
            "M3 16l5.2-5.2 3.6 3.6 2.6-2.6L21 18",
            "M15.5 8.5h.01",
        )
    }
    val Files: ImageVector by lazy {
        strokeIcon("HertzFiles", "M3 7a2 2 0 0 1 2-2h5l2 3h7a2 2 0 0 1 2 2v9H3z")
    }
    val Spaces: ImageVector by lazy {
        strokeIcon(
            "HertzSpaces",
            "M5.5 4h5a1.5 1.5 0 0 1 1.5 1.5v5A1.5 1.5 0 0 1 10.5 12h-5A1.5 1.5 0 0 1 4 10.5v-5A1.5 1.5 0 0 1 5.5 4z",
            "M13.5 4h5A1.5 1.5 0 0 1 20 5.5v5a1.5 1.5 0 0 1-1.5 1.5h-5A1.5 1.5 0 0 1 12 10.5v-5A1.5 1.5 0 0 1 13.5 4z",
            "M5.5 13h5a1.5 1.5 0 0 1 1.5 1.5v5A1.5 1.5 0 0 1 10.5 21h-5A1.5 1.5 0 0 1 4 19.5v-5A1.5 1.5 0 0 1 5.5 13z",
            "M13.5 13h5a1.5 1.5 0 0 1 1.5 1.5v5a1.5 1.5 0 0 1-1.5 1.5h-5a1.5 1.5 0 0 1-1.5-1.5v-5a1.5 1.5 0 0 1 1.5-1.5z",
        )
    }
    val MiniApps: ImageVector by lazy {
        strokeIcon(
            "HertzMiniApps",
            "M6 4h12a3 3 0 0 1 3 3v10a3 3 0 0 1-3 3H6a3 3 0 0 1-3-3V7a3 3 0 0 1 3-3z",
            "M3 9h18M8 4v5M15 13h3M15 17h3",
        )
    }
    val Office: ImageVector by lazy {
        strokeIcon(
            "HertzOffice",
            "M6 3h8l4 4v14H6z",
            "M14 3v5h5M9 12h6M9 16h6",
        )
    }
    val Video: ImageVector by lazy {
        strokeIcon(
            "HertzVideo",
            "M6 4h12a3 3 0 0 1 3 3v10a3 3 0 0 1-3 3H6a3 3 0 0 1-3-3V7a3 3 0 0 1 3-3z",
            "M10 9l5 3-5 3z",
            "M8 4v3M16 4v3",
        )
    }
    val Plus: ImageVector by lazy { strokeIcon("HertzPlus", "M12 5v14M5 12h14") }
    val Calendar: ImageVector by lazy {
        strokeIcon(
            "HertzCalendar",
            "M5 5h14a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2z",
            "M3 10h18M8 3v4M16 3v4",
        )
    }
    val Checklist: ImageVector by lazy {
        strokeIcon(
            "HertzChecklist",
            "M7 4h10a3 3 0 0 1 3 3v10a3 3 0 0 1-3 3H7a3 3 0 0 1-3-3V7a3 3 0 0 1 3-3z",
            "M8 12l2.5 2.5L16 9",
        )
    }
    val Soul: ImageVector by lazy {
        strokeIcon(
            "HertzSoul",
            "M12 3v2.4M12 18.6V21M3 12h2.4M18.6 12H21",
            "M5.8 5.8l1.7 1.7M16.5 16.5l1.7 1.7M18.2 5.8l-1.7 1.7M7.5 16.5l-1.7 1.7",
            "M12 15.2a3.2 3.2 0 1 0 0-6.4a3.2 3.2 0 0 0 0 6.4z",
        )
    }
    val Memory: ImageVector by lazy {
        strokeIcon(
            "HertzMemory",
            "M6 3h12v18H6z",
            "M9 3v18M12 8h3M12 12h3",
        )
    }
    val Agent: ImageVector by lazy {
        strokeIcon(
            "HertzAgent",
            "M12 5a8 8 0 1 0 0 16a8 8 0 0 0 0-16z",
            "M5 8 4 3l4 3",
            "M19 8l1-5-4 3",
            "M9.2 12.2a.9.9 0 1 0 0.01 0",
            "M14.8 12.2a.9.9 0 1 0 0.01 0",
            "M9 17h6",
        )
    }
    val Connectors: ImageVector by lazy {
        strokeIcon(
            "HertzConnectors",
            "M9 3v5M15 3v5",
            "M7 8h10v3a5 5 0 0 1-10 0z",
            "M12 16v5",
        )
    }
    val Account: ImageVector by lazy {
        strokeIcon(
            "HertzAccount",
            "M12 12a4 4 0 1 0 0-8a4 4 0 0 0 0 8z",
            "M4 21c0-4 3.5-6 8-6s8 2 8 6",
        )
    }
    val File: ImageVector by lazy {
        strokeIcon(
            "HertzFile",
            "M7 3h7l5 5v13H7z",
            "M14 3v5h5",
        )
    }
}
