package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlin.math.sqrt

@Composable
fun HanziCanvas(
    modifier: Modifier = Modifier,
    strokeSvgs: String,
    isDotModeEnabled: Boolean,
    showHint: Boolean,
    hanziChar: String,
    onStrokeValidated: (Boolean, Int, Int) -> Unit, // (isValid, currentMatchedCount, totalStrokesNeeded)
    onResetTriggered: (onClear: () -> Unit) -> Unit = {}
) {
    // Active and completed strokes backed by highly optimized Compose SnapshotStateLists
    val activeUserStrokePoints = remember { mutableStateListOf<Offset>() }
    val completedUserStrokes = remember { mutableStateListOf<List<Offset>>() }

    // SVG parsed target stroke representations
    val parsedTargetStrokes = remember(strokeSvgs) {
        extractStrokes(strokeSvgs).map { parsePointsFromPath(it) }.filter { it.isNotEmpty() }
    }
    
    // Track stroke progress sequence
    var targetStrokeIndex by remember(strokeSvgs) { mutableStateOf(0) }
    
    // Track dot-mode sequential tap/connection progress
    val visitedDotIndices = remember { mutableStateListOf<Int>() }

    // Callback cleanup trigger
    LaunchedEffect(strokeSvgs) {
        completedUserStrokes.clear()
        activeUserStrokePoints.clear()
        targetStrokeIndex = 0
        visitedDotIndices.clear()
    }

    // Expose reset action
    onResetTriggered {
        completedUserStrokes.clear()
        activeUserStrokePoints.clear()
        targetStrokeIndex = 0
        visitedDotIndices.clear()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.White)
            .pointerInput(strokeSvgs, isDotModeEnabled, targetStrokeIndex) {
                detectDragGestures(
                    onDragStart = { offset ->
                        activeUserStrokePoints.clear()
                        activeUserStrokePoints.add(offset)
                    },
                    onDrag = { change, _ ->
                        val pos = change.position
                        activeUserStrokePoints.add(pos)
                        
                        // Dot-Mode Collision Detection: check if user dragged near target critical nodes
                        if (isDotModeEnabled && parsedTargetStrokes.isNotEmpty() && targetStrokeIndex < parsedTargetStrokes.size) {
                            val rawTargetPoints = parsedTargetStrokes[targetStrokeIndex]
                            val scaleX = size.width.toFloat()
                            val scaleY = size.height.toFloat()
                            
                            // Map target structural points to pixels
                            val pixelNodes = rawTargetPoints.map { pt ->
                                Offset((pt.x / 100f) * scaleX, (pt.y / 100f) * scaleY)
                            }
                            
                            // Check proximity to next required unvisited node
                            pixelNodes.forEachIndexed { nodeIdx, node ->
                                val distPx = distance(pos, node)
                                val thresholdPx = 28.dp.toPx() // forgiving touch circle bubble
                                if (distPx < thresholdPx) {
                                    if (!visitedDotIndices.contains(nodeIdx)) {
                                        // Force strict order or tolerant connection
                                        val canVisit = visitedDotIndices.isEmpty() || visitedDotIndices.last() == nodeIdx - 1
                                        if (canVisit) {
                                            visitedDotIndices.add(nodeIdx)
                                        }
                                    }
                                }
                            }
                        }
                    },
                    onDragEnd = {
                        val canvasW = size.width.toFloat()
                        val canvasH = size.height.toFloat()
                        
                        if (activeUserStrokePoints.size >= 2) {
                            val userPointsList = activeUserStrokePoints.toList()
                            
                            if (parsedTargetStrokes.isNotEmpty() && targetStrokeIndex < parsedTargetStrokes.size) {
                                val targetPoints = parsedTargetStrokes[targetStrokeIndex]
                                
                                // Map target coordinates from canonical bounds (0-100) to actual pixel dimensions
                                val scaledTarget = targetPoints.map { 
                                    Offset((it.x / 100f) * canvasW, (it.y / 100f) * canvasH) 
                                }

                                var strokePassed = false
                                if (isDotModeEnabled) {
                                    // In dot-mode, verification succeeds if they have swept through at least 65% of the nodes in order
                                    val totalNodes = scaledTarget.size
                                    val visitedCount = visitedDotIndices.size
                                    if (totalNodes > 0 && (visitedCount.toFloat() / totalNodes) >= 0.65f) {
                                        strokePassed = true
                                    }
                                } else {
                                    // Standard freehand mode: apply simplified bounding-box resampled distance-tolerance Unistroke checker
                                    strokePassed = validateStroke(
                                        userStroke = userPointsList,
                                        targetStroke = scaledTarget,
                                        threshold = canvasW * 0.28f // 28% canvas threshold is extremely forgiving and satisfying
                                    )
                                }

                                if (strokePassed) {
                                    completedUserStrokes.add(userPointsList)
                                    targetStrokeIndex++
                                    onStrokeValidated(true, targetStrokeIndex, parsedTargetStrokes.size)
                                } else {
                                    // Failed stroke verification
                                    onStrokeValidated(false, targetStrokeIndex, parsedTargetStrokes.size)
                                }
                            } else {
                                // Default append in case SVG stroke parsing not available
                                completedUserStrokes.add(userPointsList)
                            }
                        }
                        activeUserStrokePoints.clear()
                        visitedDotIndices.clear()
                    }
                )
            }
    ) {
        // High-Performance display VSYNC canvas drawing
        Canvas(modifier = Modifier.fillMaxSize()) {
            val width = size.width
            val height = size.height
            


            // Draw completed paths
            completedUserStrokes.forEach { strokePts ->
                if (strokePts.size >= 2) {
                    val p = Path().apply {
                        moveTo(strokePts[0].x, strokePts[0].y)
                        for (i in 1 until strokePts.size) {
                            lineTo(strokePts[i].x, strokePts[i].y)
                        }
                    }
                    drawPath(
                        path = p,
                        color = Color.Black,
                        style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }

            // Draw active/current stroke
            if (activeUserStrokePoints.size >= 2) {
                val p = Path().apply {
                    moveTo(activeUserStrokePoints[0].x, activeUserStrokePoints[0].y)
                    for (i in 1 until activeUserStrokePoints.size) {
                        lineTo(activeUserStrokePoints[i].x, activeUserStrokePoints[i].y)
                    }
                }
                drawPath(
                    path = p,
                    color = Color.DarkGray,
                    style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            // Fallback Dot-Node Mode rendering
            if (isDotModeEnabled && parsedTargetStrokes.isNotEmpty() && targetStrokeIndex < parsedTargetStrokes.size) {
                val targetPoints = parsedTargetStrokes[targetStrokeIndex]
                targetPoints.forEachIndexed { idx, pt ->
                    val px = (pt.x / 100f) * width
                    val py = (pt.y / 100f) * height
                    
                    val isVisited = visitedDotIndices.contains(idx)
                    val isCurrentTarget = visitedDotIndices.isEmpty() && idx == 0 || (visitedDotIndices.isNotEmpty() && visitedDotIndices.last() == idx - 1)
                    
                    // Silver nodes design with adaptive validation highlighting
                    val nodeColor = when {
                        isVisited -> Color(0xFF4CAF50) // Green connected node
                        isCurrentTarget -> Color.Black // Active target node
                        else -> Color(0xFFC0C0C0) // Silver default node
                    }
                    
                    val nodeRadius = if (isCurrentTarget) 9.dp.toPx() else 7.dp.toPx()
                    
                    drawCircle(
                        color = nodeColor,
                        radius = nodeRadius,
                        center = Offset(px, py)
                    )
                }
            }
        }
    }
}

// ------------------------------------------------------------------------
// RESAMPLING & UNISTROKE GEOMETRICAL MATH HELPERS
// ------------------------------------------------------------------------

private fun distance(p1: Offset, p2: Offset): Float {
    val dx = p1.x - p2.x
    val dy = p1.y - p2.y
    return sqrt(dx * dx + dy * dy)
}

private fun strokeLength(points: List<Offset>): Float {
    var totalLen = 0f
    for (i in 1 until points.size) {
        totalLen += distance(points[i - 1], points[i])
    }
    return totalLen
}

private fun resample(points: List<Offset>, lengthCount: Int): List<Offset> {
    if (points.isEmpty()) return List(lengthCount) { Offset.Zero }
    if (points.size == 1) return List(lengthCount) { points[0] }
    
    val targetLen = strokeLength(points)
    val interval = targetLen / (lengthCount - 1)
    
    var accumulatedDist = 0f
    val resampledList = mutableListOf(points[0])
    var curPoints = points.toMutableList()
    var i = 1
    
    while (i < curPoints.size && resampledList.size < lengthCount) {
        val p1 = curPoints[i - 1]
        val p2 = curPoints[i]
        val stepDist = distance(p1, p2)
        if (accumulatedDist + stepDist >= interval) {
            val ratio = if (stepDist == 0f) 0f else (interval - accumulatedDist) / stepDist
            val nx = p1.x + ratio * (p2.x - p1.x)
            val ny = p1.y + ratio * (p2.y - p1.y)
            val np = Offset(nx, ny)
            resampledList.add(np)
            curPoints.add(i, np) // Inject new point to interpolate continuous subsegment lines
            accumulatedDist = 0f
        } else {
            accumulatedDist += stepDist
        }
        i++
    }
    
    while (resampledList.size < lengthCount) {
        resampledList.add(points.last())
    }
    return resampledList
}

private fun validateStroke(userStroke: List<Offset>, targetStroke: List<Offset>, threshold: Float): Boolean {
    if (userStroke.size < 2 || targetStroke.size < 2) return false
    
    val samplePointsCount = 12
    val userResampled = resample(userStroke, samplePointsCount)
    val targetResampled = resample(targetStroke, samplePointsCount)
    
    var accumulatedDifference = 0f
    for (idx in 0 until samplePointsCount) {
        accumulatedDifference += distance(userResampled[idx], targetResampled[idx])
    }
    
    val averageDistanceError = accumulatedDifference / samplePointsCount
    return averageDistanceError < threshold
}

// ------------------------------------------------------------------------
// BRUTALIST SUB-JSON STRING PARSER FOR CHARACTER VECTOR STROKES
// ------------------------------------------------------------------------

fun extractStrokes(strokeSvgs: String): List<String> {
    val strokes = mutableListOf<String>()
    val quoteRegex = """"[^"]+"""".toRegex()
    val matches = quoteRegex.findAll(strokeSvgs).map { it.value.removeSurrounding("\"") }.toList()
    
    for (match in matches) {
        if (match != "strokes" && match.contains(Regex("[MLCMLC0-9]"))) {
            strokes.add(match)
        }
    }
    if (strokes.isEmpty() && strokeSvgs.isNotBlank() && !strokeSvgs.startsWith("{")) {
        strokes.add(strokeSvgs)
    }
    return strokes
}

fun parsePointsFromPath(pathData: String): List<Offset> {
    val numberRegex = """[+-]?\d+(?:\.\d+)?""".toRegex()
    val rawCoords = numberRegex.findAll(pathData).mapNotNull { it.value.toFloatOrNull() }.toList()
    
    val points = mutableListOf<Offset>()
    for (index in 0 until rawCoords.size - 1 step 2) {
        points.add(Offset(rawCoords[index], rawCoords[index + 1]))
    }
    return points
}
