package io.github.asterlywin.navora.core.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.sin

/**
 * Navora identity: shadow mask (docs/IDENTITY-fa.md, approved by Aster 2026-12-24).
 * Deep black, cold silver, and mask-eye red used sparingly — only for play,
 * the now-playing track, and the live point of a slider/waveform.
 */
object NavoraIdentity {
    val Background = Color(0xFF050607)
    val Card = Color(0xFF101214)
    val Border = Color(0xFF2A2E33)
    val TextPrimary = Color(0xFFF2F3F5)
    val TextSecondary = Color(0xFF9AA3AD)
    val Silver = Color(0xFFC7CDD6)
    val LiveRed = Color(0xFFE11D2E)

    // Light theme is the inverse: porcelain, black, dark silver, same spare red.
    val LightBackground = Color(0xFFF2F3F5)
    val LightCard = Color(0xFFFFFFFF)
    val LightBorder = Color(0xFFC9CED6)
    val LightTextPrimary = Color(0xFF0B0C0E)
    val LightTextSecondary = Color(0xFF4C545E)
    val LightSilver = Color(0xFF3E4652)
}

/**
 * Mask emblem path in a 100x100 space (21 subpaths, M/L/Z only), vectorized from
 * Aster's own generated mask with equalizer-bar teeth. Holes are negative space:
 * it must be filled even-odd or the eye/nose holes fill in.
 */
internal const val MASK_PATH_DATA: String =
        "M29.61,2 L29.7,2.08 L27.95,4.24 L26.29,6.82 L25.46,8.56 L25.04,10.14 L25.04,11.72 L25.38,12.8 L25.79" +
        ",13.54 L27.33,15.08 L30.48,17.07 L31.44,18.19 L31.85,19.19 L31.94,20.77 L31.69,22.18 L30.94,24.17 L2" +
        "9.7,26.5 L29.03,28.33 L28.95,29.4 L29.2,30.24 L29.78,31.15 L30.9,32.19 L34.64,34.43 L36.09,35.63 L37" +
        ",36.96 L38.58,40.2 L39.66,41.7 L40.62,42.65 L41.28,43.15 L42.94,43.81 L44.1,43.81 L45.43,43.23 L45.6" +
        "4,43.36 L44.89,45.02 L44.06,46.18 L43.02,47.13 L42.11,47.55 L40.62,47.55 L39.2,47.05 L37.79,46.14 L3" +
        "6.75,45.18 L35.84,44.02 L35.34,43.02 L34.35,39.29 L33.52,37.54 L31.73,35.59 L28.57,33.1 L27.2,31.73 " +
        "L26.71,30.9 L26.37,29.82 L26.37,28.24 L27.25,24.8 L25.96,26.58 L25.04,28.49 L24.8,29.49 L24.96,31.15" +
        " L25.54,32.23 L26.25,33.02 L30.32,36.26 L32.35,38.37 L33.1,39.79 L34.51,44.69 L35.01,45.68 L35.92,46" +
        ".93 L37.38,48.21 L39.2,49.21 L40.87,49.63 L42.61,49.63 L41.86,50.29 L40.41,50.75 L40.78,50.96 L43.94" +
        ",51.7 L46.01,52.78 L47.88,54.65 L49.92,57.76 L52.03,54.65 L53.9,52.78 L55.98,51.7 L59.13,50.96 L59.5" +
        "1,50.75 L58.06,50.29 L57.31,49.63 L59.05,49.63 L60.71,49.21 L62.54,48.21 L63.99,46.93 L64.91,45.68 L" +
        "65.4,44.69 L66.82,39.79 L67.56,38.37 L69.6,36.26 L73.67,33.02 L74.37,32.23 L74.96,31.15 L75.12,29.49" +
        " L74.87,28.49 L73.96,26.58 L72.67,24.8 L73.54,28.24 L73.54,29.82 L73.21,30.9 L72.71,31.73 L71.34,33." +
        "1 L68.19,35.59 L66.4,37.54 L65.57,39.29 L64.57,43.02 L64.08,44.02 L63.16,45.18 L62.12,46.14 L60.71,4" +
        "7.05 L59.3,47.55 L57.81,47.55 L56.89,47.13 L55.85,46.18 L55.02,45.02 L54.28,43.36 L54.48,43.23 L55.8" +
        "1,43.81 L56.98,43.81 L57.81,43.56 L59.3,42.65 L60.26,41.7 L61.34,40.2 L62.91,36.96 L63.83,35.63 L65." +
        "28,34.43 L69.02,32.19 L70.14,31.15 L70.72,30.24 L70.97,29.4 L70.89,28.33 L70.22,26.5 L68.98,24.17 L6" +
        "8.23,22.18 L67.98,20.77 L68.06,19.19 L68.48,18.19 L69.43,17.07 L72.59,15.08 L74.12,13.54 L74.54,12.8" +
        " L74.87,11.72 L74.87,10.14 L74.46,8.56 L73.63,6.82 L72.38,4.82 L70.22,2 L72.75,3.79 L75.87,6.65 L77." +
        "94,9.14 L79.27,11.55 L79.69,13.21 L79.61,14.21 L79.27,15.04 L78.15,16.33 L75,18.4 L74.29,19.11 L73.7" +
        "9,19.94 L73.63,21.1 L73.96,22.26 L74.62,23.51 L78.61,28.16 L79.44,29.4 L80.1,30.82 L80.52,32.48 L80." +
        "6,34.64 L80.27,36.46 L79.69,37.79 L79.11,38.62 L77.82,39.91 L75.25,41.82 L74.04,42.94 L73.04,44.35 L" +
        "72.8,44.93 L72.63,46.01 L70.93,47.22 L70.64,46.35 L70.72,45.35 L71.47,43.52 L73.34,41.49 L75.2,40.03" +
        " L72.17,40.82 L71.72,39.95 L70.84,39.16 L70.8,41.61 L69.81,43.69 L69.14,45.76 L69.14,48.01 L69.56,49" +
        ".42 L68.64,50.75 L66.44,52.62 L64.2,54.03 L58.14,56.85 L53.16,59.43 L52.95,59.38 L53.11,58.47 L54.03" +
        ",56.81 L56.15,55.11 L58.35,53.65 L58.3,53.53 L56.89,54.03 L54.24,55.27 L53.2,56.15 L52.2,57.39 L51.2" +
        ",59.22 L50,62.17 L48.71,59.22 L47.72,57.39 L46.72,56.15 L45.68,55.27 L43.02,54.03 L41.61,53.53 L41.5" +
        "7,53.65 L43.77,55.11 L45.89,56.81 L46.72,58.22 L46.97,59.22 L46.97,59.38 L46.76,59.43 L41.78,56.85 L" +
        "35.72,54.03 L33.47,52.62 L31.27,50.75 L30.36,49.42 L30.78,48.01 L30.78,45.76 L30.44,44.52 L29.11,41." +
        "61 L29.07,39.16 L28.2,39.95 L27.74,40.82 L24.71,40.03 L26.58,41.49 L28.45,43.52 L29.2,45.35 L29.28,4" +
        "6.35 L28.99,47.22 L27.29,46.01 L27.29,45.6 L26.87,44.35 L25.88,42.94 L24.67,41.82 L22.1,39.91 L20.81" +
        ",38.62 L19.73,36.71 L19.31,34.64 L19.31,33.14 L19.56,31.65 L19.98,30.4 L21.31,28.16 L25.29,23.51 L25" +
        ".96,22.26 L26.29,21.1 L26.21,20.19 L25.63,19.11 L24.92,18.4 L21.76,16.33 L20.81,15.29 L20.39,14.46 L" +
        "20.23,13.71 L20.39,12.3 L21.22,10.3 L23.22,7.56 L26.08,4.7 Z M49.79,19.94 L50.12,19.94 L51.29,26.75 " +
        "L52.45,31.98 L53.07,32.85 L56.6,35.97 L57.6,37.63 L57.31,37.75 L56.39,37.42 L55.23,37.42 L54.15,38 L" +
        "53.2,39.12 L52.78,39.95 L52.45,41.28 L52.45,43.02 L52.87,44.77 L54.03,46.84 L55.36,48.26 L56.1,50.42" +
        " L54.65,50.62 L53.16,51.37 L52.12,52.41 L50,55.27 L49.63,54.98 L47.8,52.41 L46.76,51.37 L45.27,50.62" +
        " L43.81,50.42 L44.56,48.26 L45.89,46.84 L47.05,44.77 L47.47,43.02 L47.47,41.28 L47.13,39.95 L46.72,3" +
        "9.12 L45.76,38 L44.69,37.42 L43.52,37.42 L42.61,37.75 L42.32,37.71 L42.57,37.04 L43.31,35.97 L46.84," +
        "32.85 L47.47,31.98 L48.63,26.75 Z M49.88,30.65 L50,30.61 L50.12,30.9 L50.62,33.39 L51.04,34.3 L51.79" +
        ",35.38 L53.2,36.8 L53.2,36.96 L52.03,38.04 L51.08,39.58 L50.96,39.45 L51.04,37.29 L50,35.67 L49.79,3" +
        "5.8 L48.88,37.29 L48.96,39.45 L48.84,39.58 L47.88,38.04 L46.72,36.96 L46.72,36.8 L48.13,35.38 L48.88" +
        ",34.3 L49.29,33.39 Z M49.88,43.69 L50,43.65 L50.12,43.85 L51.2,47.01 L52.53,49.34 L51.37,50 L50,53.1" +
        "1 L49.63,52.66 L49.13,51.16 L48.55,50 L47.38,49.42 L49.04,46.26 Z M23.8,45.93 L24.26,45.97 L26,46.8 " +
        "L27.74,48.05 L29.2,49.75 L30.11,51.91 L30.19,53.07 L29.86,54.48 L28.95,55.98 L27.87,57.06 L27.33,58." +
        "26 L23.43,55.85 L22.97,55.73 L26.54,59.55 L27.62,61.04 L28.12,62.46 L28.03,65.94 L30.28,68.19 L31.11" +
        ",69.76 L31.11,71.92 L29.94,74.66 L29.53,76.66 L32.1,73.83 L32.39,73.71 L33.35,74.91 L34.1,76.57 L35." +
        "51,81.06 L37.42,86.37 L37.63,86.5 L38.29,85.92 L38.54,86 L42.19,88.91 L43.23,90.03 L44.39,92.93 L45." +
        "68,94.14 L46.43,94.47 L46.8,94.43 L45.89,92.44 L46.14,91.61 L46.51,91.23 L47.34,91.4 L48.13,92.1 L48" +
        ".63,93.18 L48.71,94.26 L48.21,96.34 L47.59,97.96 L46.84,97.63 L45.18,96.46 L43.36,94.89 L41.24,91.61" +
        " L39.87,90.15 L38.96,89.49 L38.12,89.16 L37.63,89.32 L37.09,89.94 L36.67,91.11 L36.46,91.31 L35.43,9" +
        "0.03 L34.1,87.79 L34.76,86.62 L34.84,85.38 L34.6,84.55 L33.68,82.97 L32.15,81.35 L31.4,80.77 L29.65," +
        "79.69 L28.03,78.98 L28.12,77.24 L28.62,74.08 L28.62,71.84 L28.28,70.51 L27.12,68.6 L25.21,66.53 L25." +
        "71,65.78 L25.79,64.28 L25.29,62.46 L24.8,61.46 L23.63,59.8 L20.23,56.06 L20.31,54.24 L20.85,51.54 L2" +
        "1.56,52.57 L22.6,53.7 L23.84,54.36 L24.67,54.36 L25.09,54.19 L25.79,53.49 L25.96,53.07 L26.21,51.91 " +
        "L25.96,50.25 L25.54,49.09 Z M75.87,45.93 L76.08,45.89 L76.12,46.01 L75.04,47.76 L73.96,50.25 L73.71," +
        "51.58 L73.96,53.07 L74.12,53.49 L74.83,54.19 L75.25,54.36 L76.08,54.36 L77.32,53.7 L78.36,52.57 L79." +
        "07,51.54 L79.61,54.24 L79.69,56.06 L76.28,59.8 L75.12,61.46 L74.62,62.46 L74.12,64.28 L74.21,65.78 L" +
        "74.71,66.53 L72.8,68.6 L71.63,70.51 L71.3,71.84 L71.3,74.08 L71.8,77.24 L71.88,78.98 L70.26,79.69 L6" +
        "8.52,80.77 L67.77,81.35 L66.24,82.97 L65.32,84.55 L65.07,85.38 L65.16,86.62 L65.82,87.79 L64.49,90.0" +
        "3 L63.45,91.31 L63.25,91.11 L62.83,89.94 L62.29,89.32 L61.79,89.16 L60.96,89.49 L60.05,90.15 L58.68," +
        "91.61 L56.56,94.89 L54.73,96.46 L53.07,97.63 L52.33,97.96 L51.7,96.34 L51.2,94.26 L51.29,93.18 L51.7" +
        "9,92.1 L52.57,91.4 L53.4,91.23 L53.78,91.61 L54.03,92.44 L53.11,94.43 L53.49,94.47 L54.24,94.14 L55." +
        "52,92.93 L56.69,90.03 L57.72,88.91 L61.38,86 L61.63,85.92 L62.29,86.5 L62.5,86.37 L64.41,81.06 L65.8" +
        "2,76.57 L66.57,74.91 L67.52,73.71 L67.81,73.83 L70.39,76.66 L70.06,74.91 L68.81,71.92 L68.81,69.76 L" +
        "69.64,68.19 L71.88,65.94 L71.8,62.46 L72.3,61.04 L73.38,59.55 L76.95,55.73 L76.49,55.85 L72.59,58.26" +
        " L72.05,57.06 L70.97,55.98 L70.06,54.48 L69.72,53.07 L69.81,51.91 L70.72,49.75 L72.17,48.05 L73.92,4" +
        "6.8 Z M32.69,54.32 L32.93,54.48 L34.6,57.56 L36.55,59.43 L37.29,59.84 L38.79,60.34 L42.19,60.84 L43." +
        "69,61.25 L45.52,62.08 L46.06,62.62 L45.93,62.83 L43.61,62.17 L41.74,62.12 L43.36,62.83 L44.85,63.99 " +
        "L45.81,65.11 L47.59,67.9 L47.72,67.85 L47.72,67.44 L47.55,66.44 L46.8,63.95 L46.8,63.54 L47.22,62.62" +
        " L47.34,60.84 L48.55,62.54 L49.92,65.65 L50.21,65.36 L51.37,62.54 L52.2,61.21 L52.62,60.88 L52.7,62." +
        "62 L53.11,63.54 L53.11,63.95 L52.37,66.44 L52.2,67.44 L52.2,67.85 L52.33,67.9 L54.11,65.11 L55.07,63" +
        ".99 L56.56,62.83 L58.18,62.12 L56.31,62.17 L53.99,62.83 L53.86,62.62 L54.4,62.08 L56.23,61.25 L57.72" +
        ",60.84 L61.13,60.34 L62.62,59.84 L63.37,59.43 L65.32,57.56 L67.19,54.28 L67.23,55.31 L66.57,57.72 L6" +
        "5.49,59.38 L64.24,60.55 L65.7,59.84 L66.9,58.8 L67.9,57.31 L68.6,55.19 L70.14,57.97 L69.31,59.55 L68" +
        ".23,60.96 L65.7,63.33 L63.87,64.57 L63.2,64.82 L60.13,64.66 L57.72,64.82 L56.31,65.4 L54.61,66.78 L5" +
        "4.11,67.44 L53.94,68.1 L56.77,70.93 L57.6,72.01 L56.23,72.63 L55.4,73.21 L52.91,75.87 L52.7,75.58 L5" +
        "2.7,73.58 L52.95,72.67 L53.4,71.88 L53.9,72.3 L54.24,72.3 L54.53,72.09 L54.86,71.43 L54.78,70.6 L54." +
        "24,69.89 L53.32,69.47 L52.66,69.56 L52.08,69.89 L51.12,70.93 L50,73.21 L49.79,73.09 L48.8,70.93 L47." +
        "84,69.89 L46.93,69.47 L46.6,69.47 L45.68,69.89 L45.14,70.6 L45.06,71.43 L45.39,72.09 L45.68,72.3 L46" +
        ".01,72.3 L46.51,71.88 L46.97,72.67 L47.22,73.58 L47.22,75.58 L47.01,75.87 L44.52,73.21 L43.69,72.63 " +
        "L42.32,72.01 L43.15,70.93 L45.97,68.1 L45.81,67.44 L44.85,66.32 L43.61,65.4 L41.78,64.74 L39.79,64.6" +
        "6 L36.71,64.82 L36.05,64.57 L34.97,63.91 L32.98,62.25 L31.69,60.96 L30.61,59.55 L29.78,57.97 L31.31," +
        "55.19 L32.02,57.31 L33.02,58.8 L34.22,59.84 L35.67,60.55 L34.43,59.38 L33.35,57.72 L32.85,56.23 Z M2" +
        "8.45,59.22 L28.57,59.18 L29.2,59.8 L30.53,61.96 L33.27,64.87 L34.6,66.94 L35.63,67.9 L37.46,68.64 L3" +
        "8.62,68.81 L40.95,68.73 L43.56,68.19 L43.11,68.64 L41.53,69.56 L40.2,69.97 L38.83,70.1 L39.54,70.47 " +
        "L40.28,70.64 L41.82,70.51 L39.66,72.42 L38.96,73.79 L37.67,72.01 L36.96,71.3 L36.05,70.72 L34.8,70.5" +
        "5 L32.77,71.34 L32.77,69.27 L32.19,67.77 L31.23,66.65 L29.53,65.45 L29.61,62.21 L29.11,60.55 Z M71.3" +
        ",59.22 L71.47,59.22 L70.8,60.55 L70.3,62.21 L70.39,65.45 L68.69,66.65 L67.73,67.77 L67.15,69.27 L67." +
        "15,71.34 L65.11,70.55 L63.87,70.72 L62.96,71.3 L62.25,72.01 L60.96,73.79 L60.26,72.42 L58.1,70.51 L5" +
        "9.63,70.64 L60.38,70.47 L61.09,70.1 L59.72,69.97 L58.39,69.56 L56.81,68.64 L56.35,68.19 L58.97,68.73" +
        " L61.29,68.81 L62.46,68.64 L64.28,67.9 L65.32,66.94 L66.65,64.87 L68.73,62.79 L70.72,59.8 Z M35.01,7" +
        "2.26 L35.38,72.21 L36.05,72.46 L37.09,73.42 L37.67,74.33 L38.25,75.74 L38.5,76.99 L38.5,79.98 L38.04" +
        ",82.43 L37.34,80.98 L36.67,78.32 L35.84,75.83 L34.93,73.92 L34.1,72.67 L34.47,72.38 Z M64.49,72.26 L" +
        "65.2,72.3 L65.82,72.67 L64.99,73.92 L64.08,75.83 L63.25,78.32 L62.66,80.73 L61.88,82.43 L61.42,79.98" +
        " L61.42,76.99 L61.67,75.74 L62,74.83 L62.83,73.42 L63.62,72.63 Z M49.21,74.5 L50.71,74.5 L50.66,86.7" +
        "5 L49.21,86.71 Z M42.07,75.74 L43.11,75.7 L43.23,75.83 L43.19,83.76 L42.78,83.76 L41.99,83.3 Z M56.7" +
        "7,75.74 L57.81,75.7 L57.93,75.83 L57.93,83.3 L57.14,83.76 L56.69,83.72 Z M46.64,77.49 L48.05,77.49 L" +
        "48.05,85.96 L47.92,86.08 L47.01,86 L46.55,85.79 Z M51.87,77.49 L53.28,77.49 L53.36,85.79 L52.49,86.0" +
        "8 L51.87,85.96 Z M39.74,77.65 L40.99,77.65 L40.95,82.1 L40.45,82.1 L39.74,81.72 Z M58.93,77.65 L60.1" +
        "7,77.65 L60.17,81.72 L59.47,82.1 L58.93,82.06 Z M44.23,78.9 L45.35,78.86 L45.47,78.98 L45.47,84.8 L4" +
        "5.35,84.92 L44.77,84.92 L44.15,84.55 Z M54.53,78.9 L55.65,78.86 L55.77,78.98 L55.77,84.55 L55.15,84." +
        "92 L54.57,84.92 L54.44,84.8 Z M39.74,82.89 L40.2,83.09 L42.53,85.17 L44.35,86.33 L46.6,87.33 L49.58," +
        "88.08 L50.33,88.08 L52.24,87.66 L54.73,86.75 L57.39,85.17 L60.05,82.84 L60.17,82.89 L60.09,85.46 L56" +
        ".48,88.08 L54.65,89.65 L53.4,89.65 L52.16,90.32 L50.79,91.77 L49.92,93.14 L49.13,91.77 L47.76,90.32 " +
        "L46.51,89.65 L45.27,89.65 L43.44,88.08 L39.83,85.46 Z"

/** Parses M/L/Z emblem data into subpaths of points in 100x100 space. */
internal fun parseEmblemSubpaths(data: String): List<List<Offset>> {
    val subpaths = mutableListOf<List<Offset>>()
    var current = mutableListOf<Offset>()
    val token = Regex("""([MLZ])\s*(-?\d+\.?\d*)?\s*,?\s*(-?\d+\.?\d*)?""")
    for (match in token.findAll(data)) {
        val (command, x, y) = match.destructured
        when (command) {
            "M" -> {
                if (current.isNotEmpty()) subpaths += current
                current = mutableListOf(Offset(x.toFloat(), y.toFloat()))
            }
            "L" -> current += Offset(x.toFloat(), y.toFloat())
            "Z" -> {
                if (current.isNotEmpty()) subpaths += current
                current = mutableListOf()
            }
        }
    }
    if (current.isNotEmpty()) subpaths += current
    return subpaths
}

internal fun parseMaskSubpaths(data: String = MASK_PATH_DATA): List<List<Offset>> =
    parseEmblemSubpaths(data)

private fun emblemPath(data: String): Path = Path().apply {
    fillType = PathFillType.EvenOdd
    for (subpath in parseEmblemSubpaths(data)) {
        if (subpath.isEmpty()) continue
        moveTo(subpath.first().x, subpath.first().y)
        for (point in subpath.drop(1)) lineTo(point.x, point.y)
        close()
    }
}

// Parsed once, reused every frame; never re-parsed during composition/draw.
// The disc/combined data is 13k/19k chars, so this caching is load-bearing.
private val maskPath: Path by lazy { emblemPath(MASK_PATH_DATA) }
private val discPath: Path by lazy { emblemPath(DISC_PATH_DATA) }
private val discAccentPath: Path by lazy { emblemPath(DISC_ACCENT_PATH_DATA) }
private val maskDiscPath: Path by lazy { emblemPath(MASK_DISC_PATH_DATA) }
private val maskDiscAccentPath: Path by lazy { emblemPath(MASK_DISC_ACCENT_PATH_DATA) }

@Composable
private fun EmblemCanvas(
    path: Path,
    accentPath: Path?,
    modifier: Modifier,
    color: Color,
    contentDescription: String?,
) {
    Canvas(
        modifier = if (contentDescription != null) {
            modifier.semantics { this.contentDescription = contentDescription }
        } else {
            modifier
        },
    ) {
        val scaleFactor = minOf(size.width, size.height) / 100f
        val dx = (size.width - 100f * scaleFactor) / 2f
        val dy = (size.height - 100f * scaleFactor) / 2f
        translate(dx, dy) {
            scale(scaleFactor, scaleFactor, pivot = Offset.Zero) {
                drawPath(path = path, color = color)
                if (accentPath != null) {
                    drawPath(path = accentPath, color = NavoraIdentity.LiveRed)
                }
            }
        }
    }
}

/**
 * The shadow-mask emblem alone: app icon, permission screen, About.
 * [color] defaults to the theme's on-surface colour.
 */
@Composable
fun MaskEmblem(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurface,
    contentDescription: String? = null,
) = EmblemCanvas(maskPath, null, modifier, color, contentDescription)

/** Cracked-disc emblem with its red rim dot: default cover without art. */
@Composable
fun DiscEmblem(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurface,
    contentDescription: String? = null,
) = EmblemCanvas(discPath, discAccentPath, modifier, color, contentDescription)

/**
 * Combined mask+disc emblem with its red rim dot: now-playing without a
 * cover and the empty-library state.
 */
@Composable
fun MaskDiscEmblem(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurface,
    contentDescription: String? = null,
) = EmblemCanvas(maskDiscPath, maskDiscAccentPath, modifier, color, contentDescription)

/**
 * Thin divider with an angular break in the middle — a crack across the mask.
 * Used under headers and section titles instead of a plain rule.
 */
@Composable
fun CrackDivider(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.outline,
) {
    Canvas(modifier.fillMaxWidth().height(10.dp)) {
        val y = size.height / 2f
        val cx = size.width / 2f
        val crack = 14.dp.toPx()
        val drop = 4.dp.toPx()
        val path = Path().apply {
            moveTo(0f, y)
            lineTo(cx - crack, y)
            lineTo(cx - crack / 3f, y + drop)
            lineTo(cx + crack / 3f, y - drop)
            lineTo(cx + crack, y)
            lineTo(size.width, y)
        }
        drawPath(path, color = color, style = Stroke(width = 1.dp.toPx()))
    }
}

/**
 * Silver shadow shards: a fixed, deterministic scatter of elongated crystal
 * slivers. Static (no animation loop), so it costs one draw and no battery.
 * Identity rule: only on the now-playing screen and the empty-library state.
 */
@Composable
fun ShadowShards(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    count: Int = 26,
) {
    Canvas(modifier) {
        for (i in 0 until count) {
            // Deterministic pseudo-random placement from the index alone.
            val fx = frac(sin(i * 127.1f) * 43758.5453f)
            val fy = frac(sin(i * 311.7f) * 12543.1234f)
            val len = (10f + 26f * frac(sin(i * 74.7f) * 9876.5432f)).dp.toPx()
            val wid = len * 0.22f
            val x = fx * size.width
            val y = fy * size.height
            val tilt = (frac(sin(i * 39.3f) * 5432.1f) - 0.5f) * wid * 2f
            val shard = Path().apply {
                moveTo(x, y - len / 2f)
                lineTo(x + wid / 2f + tilt, y)
                lineTo(x, y + len / 2f)
                lineTo(x - wid / 2f + tilt, y)
                close()
            }
            drawPath(shard, color = color.copy(alpha = 0.10f + 0.10f * fx))
        }
    }
}

private fun frac(value: Float): Float = value - kotlin.math.floor(value)

/**
 * Thin sharp slider with a small diamond thumb (white with a live-red centre),
 * per the identity. Wraps Material3 Slider so accessibility/seek semantics stay.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SharpSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
    colors: SliderColors = SliderDefaults.colors(
        thumbColor = MaterialTheme.colorScheme.onSurface,
        activeTrackColor = MaterialTheme.colorScheme.primary,
        inactiveTrackColor = MaterialTheme.colorScheme.outline,
    ),
) {
    Slider(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        valueRange = valueRange,
        steps = steps,
        onValueChangeFinished = onValueChangeFinished,
        colors = colors,
        thumb = {
            Box(
                Modifier
                    .size(14.dp)
                    .rotate(45f)
                    .background(MaterialTheme.colorScheme.onSurface)
                    .border(1.dp, MaterialTheme.colorScheme.background),
                contentAlignment = androidx.compose.ui.Alignment.Center,
            ) {
                Box(Modifier.size(4.dp).background(NavoraIdentity.LiveRed))
            }
        },
    )
}
