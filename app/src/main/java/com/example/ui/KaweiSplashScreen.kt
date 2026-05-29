package com.example.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.random.Random

// High-performance game-loop 3D star object for cinematic parallax
private class CosmicStar(
    var x: Float, // horizontal coordinates (-1.0 to 1.0)
    var y: Float, // vertical coordinates (-1.0 to 1.0)
    var z: Float, // depth coordinate (1.0 to 1000.0)
    var brightness: Float
)

@Composable
fun KaweiSplashScreen(onFinished: () -> Unit) {
    // 60FPS timing ticker State
    var frameTick by remember { mutableStateOf(0L) }
    
    // Animation transitions
    val duration = 3000 // 3 seconds splash
    val startTime = remember { System.currentTimeMillis() }
    
    // Keep track of warp acceleration
    var speedMultiplier by remember { mutableStateOf(1f) }
    
    // Seed starfield on launch
    val starCount = 180
    val stars = remember {
        List(starCount) {
            CosmicStar(
                x = Random.nextFloat() * 2f - 1f,
                y = Random.nextFloat() * 2f - 1f,
                z = Random.nextFloat() * 999f + 1f,
                brightness = Random.nextFloat() * 0.4f + 0.6f
            )
        }
    }

    // Launch High-Performance Render Loop
    LaunchedEffect(Unit) {
        val speedAnim = Animatable(2f)
        // Warp speed boost towards the end of splash
        launchInScope {
            delay(1200)
            speedAnim.animateTo(
                targetValue = 45f,
                animationSpec = tween(durationMillis = 1500, easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f))
            )
        }
        
        while (System.currentTimeMillis() - startTime < duration) {
            withFrameMillis { time ->
                frameTick = time
                speedMultiplier = speedAnim.value
            }
        }
        onFinished()
    }

    // Calculate elapsed ratio for Logo Scale Parallax
    val elapsed = (frameTick - startTime).coerceAtLeast(0L).toFloat() / duration
    val progress = elapsed.coerceIn(0f, 1f)
    
    // Dynamic exponential scale representing absolute Z-axis deep parallax movement
    val textScale = (1.5f - progress * 1.5f).coerceAtLeast(0.01f)
    // Logo text alpha: starts bright, fades out as it shrinks
    val textAlpha = if (progress < 0.8f) (1f - progress * 1.2f).coerceIn(0f, 1f) else 0f
    
    // Screen alpha: fade out the entire splash in the final 300ms
    val screenAlpha = if (progress > 0.9f) {
        val remaining = (1f - progress) / 0.1f
        remaining.coerceIn(0f, 1f)
    } else {
        1f
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .alpha(screenAlpha),
        contentAlignment = Alignment.Center
    ) {
        // Butter-smooth frame-driven starfield layout
        Canvas(modifier = Modifier.fillMaxSize()) {
            val width = size.width
            val height = size.height
            val halfWidth = width / 2f
            val halfHeight = height / 2f
            
            // Render and update star positions inside draw context
            // No recompositions are triggered by changing these coordinate objects!
            stars.forEach { star ->
                // Move stars towards us by reducing Z depth
                star.z -= 1.8f * speedMultiplier
                
                // Recycled outer boundary check to keep stellar flux contiguous
                if (star.z <= 0) {
                    star.z = 1000f
                    star.x = Random.nextFloat() * 2f - 1f;
                    star.y = Random.nextFloat() * 2f - 1f;
                }
                
                // Perspective projection conversion
                val px = (star.x * 500f / (star.z / 1000f)) + halfWidth
                val py = (star.y * 500f / (star.z / 1000f)) + halfHeight
                
                // Render stars if projection falls inside boundaries
                if (px in 0f..width && py in 0f..height) {
                    // Star size scales up, brightness glows as they get closer (smaller Z)
                    val proximity = (1000f - star.z) / 1000f
                    val starRadius = (1.dp.toPx() + proximity * 4.dp.toPx())
                    val alpha = (star.brightness * proximity).coerceIn(0f, 1f)
                    
                    // Silver and white stars
                    val colorValue = (180f + proximity * 75f).toInt().coerceIn(0, 255)
                    val starColor = Color(colorValue, colorValue, colorValue, (alpha * 255).toInt())
                    
                    drawCircle(
                        color = starColor,
                        radius = starRadius,
                        center = androidx.compose.ui.geometry.Offset(px, py)
                    )
                }
            }
        }

        // Kinetic logo text fading and sliding into infinite deep sky parallax
        Text(
            text = "KAWEI",
            color = Color.White,
            fontSize = 42.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Black,
            modifier = Modifier
                .graphicsLayer(
                    scaleX = textScale,
                    scaleY = textScale,
                    alpha = textAlpha,
                    translationY = -(progress * 130f) // continuous recede slide
                )
        )
    }
}

// Inline coroutine helper wrapper
private fun CoroutineScope.launchInScope(block: suspend CoroutineScope.() -> Unit) {
    this.launch(block = block)
}
