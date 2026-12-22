package com.terminalwidget.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Thin line icons drawn for the app (24 grid, 1.8 stroke), so the look stays consistent. */
object TwIcons {
    private fun icon(name: String, vararg paths: String, width: Float = 1.8f): ImageVector {
        val b = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        paths.forEach { d ->
            b.addPath(
                pathData = addPathNodes(d), fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = width,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
            )
        }
        return b.build()
    }

    val Watchlist = icon("watchlist", "M3,17 L9,11 L13,15 L21,7", "M16,7 L21,7 L21,12")
    val Depot = icon("depot", "M12,3.5 A8.5,8.5 0 1,0 20.5,12 L12,12 Z", "M15,3.2 A8.5,8.5 0 0,1 20.8,9 L15,9 Z")
    val Bell = icon("bell", "M6,16.5 L6,11 A6,6 0 0,1 18,11 L18,16.5 L19.5,18 L4.5,18 Z", "M10,21 L14,21")
    val More = icon("more", "M4,7 L20,7", "M4,12 L20,12", "M4,17 L14,17")
    val Search = icon("search", "M10.5,4 A6.5,6.5 0 1,0 10.5,17 A6.5,6.5 0 1,0 10.5,4 Z", "M15.5,15.5 L20,20")
    val Wallet = icon("wallet", "M4,7 L18,7 A2,2 0 0,1 20,9 L20,18 A2,2 0 0,1 18,20 L6,20 A2,2 0 0,1 4,18 Z", "M4,7 L4,6 A2,2 0 0,1 6,4 L16,4", "M16,13.5 L17,13.5")
    val Receipt = icon("receipt", "M6,3 L18,3 L18,21 L15,19 L12,21 L9,19 L6,21 Z", "M9,8 L15,8", "M9,12 L15,12")
    val Chart = icon("chart", "M4,4 L4,20 L20,20", "M8,15 L11,11 L14,13 L19,7")
    val Import = icon("import", "M12,4 L12,15", "M7.5,10.5 L12,15 L16.5,10.5", "M5,19 L19,19")
    val Shield = icon("shield", "M12,3 L19,6 L19,11 C19,15.5 16,19 12,21 C8,19 5,15.5 5,11 L5,6 Z")
    val Link = icon("link", "M10,14 L14,10", "M8.5,16.5 L7,18 A3,3 0 0,1 3,14 L6,11 A3,3 0 0,1 10,11", "M15.5,7.5 L17,6 A3,3 0 0,1 21,10 L18,13 A3,3 0 0,1 14,13")
    val Widget = icon("widget", "M4,4 L10,4 L10,10 L4,10 Z", "M14,4 L20,4 L20,10 L14,10 Z", "M4,14 L10,14 L10,20 L4,20 Z", "M14,14 L20,14 L20,20 L14,20 Z")
    val Eye = icon("eye", "M2.5,12 C5,7 8.5,5 12,5 C15.5,5 19,7 21.5,12 C19,17 15.5,19 12,19 C8.5,19 5,17 2.5,12 Z", "M12,9 A3,3 0 1,0 12,15 A3,3 0 1,0 12,9 Z")
    val EyeOff = icon("eyeoff", "M2.5,12 C5,7 8.5,5 12,5 C15.5,5 19,7 21.5,12 C19,17 15.5,19 12,19 C8.5,19 5,17 2.5,12 Z", "M4,4 L20,20")
    val Expand = icon("expand", "M4,9 L4,4 L9,4", "M15,4 L20,4 L20,9", "M20,15 L20,20 L15,20", "M9,20 L4,20 L4,15")
    val Tune = icon("tune", "M4,8 L13,8", "M18,8 L20,8", "M15.5,5.5 A2.5,2.5 0 1,0 15.5,10.5 A2.5,2.5 0 1,0 15.5,5.5 Z", "M4,16 L6,16", "M11,16 L20,16", "M8.5,13.5 A2.5,2.5 0 1,0 8.5,18.5 A2.5,2.5 0 1,0 8.5,13.5 Z")
    val Calendar = icon("calendar", "M5,6 L19,6 L19,20 L5,20 Z", "M5,10.5 L19,10.5", "M9,3.5 L9,7.5", "M15,3.5 L15,7.5")
    val Left = icon("left", "M14.5,6 L8.5,12 L14.5,18")
    val Right = icon("right", "M9.5,6 L15.5,12 L9.5,18")
    val Plus = icon("plus", "M12,5 L12,19", "M5,12 L19,12")
    val Minus = icon("minus", "M5,12 L19,12")
    val Close = icon("close", "M6,6 L18,18", "M18,6 L6,18")
    val Globe = icon("globe", "M12,3 A9,9 0 1,0 12,21 A9,9 0 1,0 12,3 Z", "M3,12 L21,12", "M12,3 C15,6 15,18 12,21 C9,18 9,6 12,3 Z")
}
