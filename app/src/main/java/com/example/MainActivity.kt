package com.example

import android.content.Context
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.room.Room
import com.example.data.db.AppDatabase
import com.example.data.model.ErrorCategory
import com.example.data.model.Flashcard
import com.example.data.model.GrammarRule
import com.example.data.repository.HanziRepository
import com.example.ui.HanziViewModel
import com.example.ui.HanziViewModelFactory
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Initialize SQLite Room Lazily
        val db = Room.databaseBuilder(
            applicationContext,
            AppDatabase::class.java,
            "hanzi-metrics-db"
        ).fallbackToDestructiveMigration().build()

        val repository = HanziRepository(db)
        val viewModelFactory = HanziViewModelFactory(repository)

        setContent {
            MyApplicationTheme {
                val viewModel: HanziViewModel = viewModel(factory = viewModelFactory)
                var showSplash by remember { mutableStateOf(true) }
                if (showSplash) {
                    com.example.ui.KaweiSplashScreen(onFinished = { showSplash = false })
                } else {
                    MainLayout(viewModel)
                }
            }
        }
    }
}

@Composable
fun MainLayout(viewModel: HanziViewModel) {
    var activeTab by remember { mutableStateOf("DASHBOARD") }
    var showImportConsole by remember { mutableStateOf(false) }

    // Observers from ViewModel StateFlows
    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    val allCards by viewModel.allCards.collectAsStateWithLifecycle()
    val allGrammarRules by viewModel.filteredGrammarRules.collectAsStateWithLifecycle()
    val activityLogs by viewModel.activityLogs.collectAsStateWithLifecycle()
    val showSuccessToast by viewModel.showImportSuccessToast.collectAsStateWithLifecycle()
    val importProgress by viewModel.importProgress.collectAsStateWithLifecycle()
    val importProgressMsg by viewModel.importProgressMessage.collectAsStateWithLifecycle()
    val lastImportDeckTitle by viewModel.lastImportedDeckTitle.collectAsStateWithLifecycle()

    // Auto-dismiss the import overlay when execution completes
    LaunchedEffect(importProgress) {
        if (importProgress == 100) {
            kotlinx.coroutines.delay(600)
            showImportConsole = false
        }
    }

    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        bottomBar = {
            CustomBottomBar(
                activeTab = activeTab,
                onTabSelect = { activeTab = it }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background)
        ) {
            Crossfade(
                targetState = activeTab,
                label = "TabTransition"
            ) { tab ->
                when (tab) {
                    "DASHBOARD" -> DashboardScreen(
                        viewModel = viewModel,
                        onStartReview = { activeTab = "PRACTICE" }
                    )
                    "PRACTICE" -> PracticeScreen(viewModel = viewModel)
                    "LIBRARY" -> LibraryScreen(
                        viewModel = viewModel,
                        allRules = allGrammarRules,
                        onOpenImportConsole = { showImportConsole = true }
                    )
                    "PROFILE" -> AnalyticsScreen(
                        viewModel = viewModel,
                        onSelectChar = { charStr ->
                            // Look up if character is in flashcards & trigger practice tab focus
                            coroutineScope.launch {
                                val cards = viewModel.allCards.value
                                val index = cards.indexOfFirst { it.hanzi == charStr }
                                if (index != -1) {
                                    activeTab = "PRACTICE"
                                } else {
                                    Toast.makeText(context, "Glyph $charStr not imported yet in lessons.", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        onPracticeWeaknesses = { activeTab = "PRACTICE" }
                    )
                }
            }

            // CSV Import Console overlay
            if (showImportConsole || importProgress != null) {
                ImportConsole(
                    onDismiss = { showImportConsole = false },
                    onConfirmImport = { csvText ->
                        viewModel.parseAndProcessCsv(csvText, 1L)
                    },
                    progress = importProgress,
                    progressMsg = importProgressMsg
                )
            }

            // Success Toast notification
            if (showSuccessToast) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp)
                        .align(Alignment.TopCenter)
                ) {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        shape = RoundedCornerShape(0.dp),
                        modifier = Modifier
                            .fillMaxWidth(0.9f)
                            .border(2.dp, Color.White)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Default.CheckCircle,
                                    contentDescription = "Success",
                                    tint = Color.White
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "DECK IMPORTED: $lastImportDeckTitle | parsed cards synced",
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            IconButton(onClick = { viewModel.dismissToast() }) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "Dismiss",
                                    tint = Color.White
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// Visual navigation elements with brutalist absolute 0px border curves
@Composable
fun CustomBottomBar(activeTab: String, onTabSelect: (String) -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars),
        color = MaterialTheme.colorScheme.background,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val tabs = listOf(
                Triple("DASHBOARD", Icons.Default.Home, "DASHBOARD"),
                Triple("PRACTICE", Icons.Default.Edit, "PRACTICE"),
                Triple("LIBRARY", Icons.Default.List, "LIBRARY"),
                Triple("PROFILE", Icons.Default.Person, "PROFILE")
            )

            tabs.forEach { (key, icon, label) ->
                val isActive = activeTab == key
                Column(
                    modifier = Modifier
                        .clickable { onTabSelect(key) }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .testTag("nav_tab_$key"),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = label,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                        color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                    )
                }
            }
        }
    }
}

@Composable
fun DashboardScreen(viewModel: HanziViewModel, onStartReview: () -> Unit) {
    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    val allCards by viewModel.allCards.collectAsStateWithLifecycle()

    val currentHourChar = allCards.firstOrNull() // 永

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Top Header
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column {
                    Text(
                        text = "STATUS: READY",
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.outline,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "COMMAND_CENTER",
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Default,
                        letterSpacing = (-0.5).sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "STREAK_STABILITY",
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.outline
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "${currentUser?.streak_count ?: 14} DAY STREAK",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        // Daily Review CTA block
        item {
            Button(
                onClick = onStartReview,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(0.dp))
                    .testTag("start_review_button"),
                shape = RoundedCornerShape(0.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                contentPadding = PaddingValues(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "START DAILY REVIEW",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.W900,
                        fontSize = 14.sp
                    )
                    Icon(
                        Icons.Default.ArrowForward,
                        contentDescription = "Go",
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // Circular progress indicators (Bento overview block)
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(0.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(16.dp)
            ) {
                Column {
                    Text(
                        text = "METRIC_OVERVIEW",
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.outline,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(16.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceAround
                    ) {
                        MetricArcProgress(
                            label = "HSK 2: ACQUISITION",
                            percentage = 0.64f,
                            percentText = "64%"
                        )
                        MetricArcProgress(
                            label = "DAILY GOAL: LOAD",
                            percentage = 0.80f,
                            percentText = "80%"
                        )
                    }
                }
            }
        }

        // Character of the Hour Display
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(0.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "CHARACTER_OF_THE_HOUR",
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.outline,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(16.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(96.dp)
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(0.dp))
                                .background(MaterialTheme.colorScheme.background),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = currentHourChar?.hanzi ?: "永",
                                fontSize = 52.sp,
                                fontFamily = FontFamily.Serif,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${currentHourChar?.hanzi ?: "永"} (${currentHourChar?.meaning ?: "Permanence"})",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Contains standard basic strokes of calligraphy script. Mastering this constitutes critical aesthetic core.",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                lineHeight = 16.sp
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                TagWidget("STROKES: ${currentHourChar?.stroke_count ?: 8}")
                                TagWidget("HSK ${currentHourChar?.hsk_level ?: 1}")
                                TagWidget("RADICAL: ${currentHourChar?.radical_breakdown?.split(" ")?.firstOrNull() ?: "水"}")
                            }
                        }
                    }
                }
            }
        }

        // Milestones and modules
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Milestone listing
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(0.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(12.dp)
                ) {
                    Column {
                        Text(
                            text = "UPCOMING",
                            fontSize = 9.sp,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.outline,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        MilestoneRow("HSK 4 Mock", "IN 2 DAYS")
                        MilestoneRow("500 Characters", "98%")
                        MilestoneRow("Grammar Pack", "LOCKED", true)
                    }
                }

                // Advanced poetry structure card
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(0.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(12.dp)
                ) {
                    Column {
                        Text(
                            text = "ADVANCED_MODULE",
                            fontSize = 9.sp,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.outline,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Classical Poetry Structure",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Synthesizing dynamic context metrics over literary verses.",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            lineHeight = 14.sp
                        )
                    }
                }
            }
        }

        // Status Bar
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(0.dp))
                    .padding(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .background(MaterialTheme.colorScheme.primary)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "SYSTEM ONLINE // RAW_SYNC",
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Text(
                        text = "LATENCY: 12ms",
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            }
        }
    }
}

@Composable
fun MilestoneRow(task: String, status: String, isLocked: Boolean = false) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (isLocked) {
                Icon(Icons.Default.Lock, contentDescription = "Locked", modifier = Modifier.size(10.dp), tint = MaterialTheme.colorScheme.outline)
                Spacer(modifier = Modifier.width(4.dp))
            }
            Text(task, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(status, fontSize = 10.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.outline, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun TagWidget(text: String) {
    Box(
        modifier = Modifier
            .background(MaterialTheme.colorScheme.outlineVariant)
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            text = text,
            fontSize = 9.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
fun MetricArcProgress(label: String, percentage: Float, percentText: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier.size(84.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokeWidth = 6.dp.toPx()
                // Gray track
                drawArc(
                    color = Color(0xFF2A2A2A),
                    startAngle = -225f,
                    sweepAngle = 270f,
                    useCenter = false,
                    style = Stroke(strokeWidth, cap = StrokeCap.Butt),
                    size = Size(size.width - strokeWidth, size.height - strokeWidth)
                )
                // White progress arc
                drawArc(
                    color = Color.White,
                    startAngle = -225f,
                    sweepAngle = 270f * percentage,
                    useCenter = false,
                    style = Stroke(strokeWidth, cap = StrokeCap.Butt),
                    size = Size(size.width - strokeWidth, size.height - strokeWidth)
                )
            }
            Text(
                text = percentText,
                fontSize = 16.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = label,
            fontSize = 9.sp,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold
        )
    }
}

// ----------------------------------------------------
// PRACTICE SCREEN (SRS REVIEW & COMPANION SENTENCE CONSTRUCTOR)
// ----------------------------------------------------
@Composable
fun PracticeScreen(viewModel: HanziViewModel) {
    var mode by remember { mutableStateOf("SRS") } // "SRS" or "SYNTAX"

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Segmented header switcher
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(0.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clickable { mode = "SRS" }
                    .background(if (mode == "SRS") MaterialTheme.colorScheme.primary else Color.Transparent)
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "SRS_GLYPH_PRACTICE",
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = if (mode == "SRS") MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.outline
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clickable { mode = "SYNTAX" }
                    .background(if (mode == "SYNTAX") MaterialTheme.colorScheme.primary else Color.Transparent)
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "SYNTAX_CONSTRUCTOR",
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = if (mode == "SYNTAX") MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.outline
                )
            }
        }

        if (mode == "SRS") {
            SrsPracticeLayout(viewModel)
        } else {
            SyntaxPracticeLayout(viewModel)
        }
    }
}

@Composable
fun SrsPracticeLayout(viewModel: HanziViewModel) {
    val currentCards by viewModel.currentDeckFlashcards.collectAsStateWithLifecycle()
    val sessionCard by viewModel.currentSessionCard.collectAsStateWithLifecycle()
    val showHint by viewModel.showHint.collectAsStateWithLifecycle()
    val isDotModeEnabled by viewModel.isDotModeEnabled.collectAsStateWithLifecycle()
    val sessionQueue by viewModel.sessionQueue.collectAsStateWithLifecycle()

    // Whenever currentCards loads, initialize the dynamic session
    LaunchedEffect(currentCards) {
        if (sessionCard == null && currentCards.isNotEmpty()) {
            viewModel.startNewSession(currentCards)
        }
    }

    if (sessionCard == null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                Icons.Default.Done,
                contentDescription = "Session Finished",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(64.dp)
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "SRS_SESSION_COMPLETED",
                fontSize = 18.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "All due cards have been dynamically reviewed! Restart to start another randomized run across the deck.",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.outline,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(24.dp))
            Button(
                onClick = { viewModel.startNewSession(currentCards) },
                shape = RoundedCornerShape(0.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(0.dp)),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Text(
                    text = "RESTART_RANDOM_RUN",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    } else {
        val card = sessionCard!!
        var resetDrawing by remember { mutableStateOf<(() -> Unit)?>(null) }
        val context = LocalContext.current

        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Pinyin and Prompt headings
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = card.hanzi,
                    fontSize = 54.sp,
                    fontStyle = FontStyle.Normal,
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "PINYIN & MEANING",
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.outline,
                        fontWeight = FontWeight.Bold
                    )
                    // Dynamic Queue size indicator
                    Text(
                        text = "[REMAINING: ${sessionQueue.size + 1}]",
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${card.pinyin.uppercase()} (${card.meaning.uppercase()})",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Black,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            // Traditional writing brush auxiliary grid + HanziCanvas Container
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.9f)
                    .aspectRatio(1f)
                    .border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(0.dp))
                    .background(Color.White)
            ) {
                // Traditional writing brush auxiliary grid
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokeW = 1.dp.toPx()
                    val gridColor = Color(0xFFE3E2E2)
                    // Center Horizontal
                    drawLine(gridColor, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), strokeWidth = strokeW)
                    // Center Vertical
                    drawLine(gridColor, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), strokeWidth = strokeW)
                    // Diagonals
                    drawLine(gridColor, Offset(0f, 0f), Offset(size.width, size.height), strokeWidth = strokeW)
                    drawLine(gridColor, Offset(size.width, 0f), Offset(0f, size.height), strokeWidth = strokeW)
                }

                // Optional faded reference glyph supporting stroke brush tracing
                if (showHint) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = card.hanzi,
                            fontSize = 180.sp,
                            fontFamily = FontFamily.Serif,
                            color = Color(0x33000000) // sharp faded opacity
                        )
                    }
                }

                // Highly optimized Game-Loop HanziCanvas
                com.example.ui.components.HanziCanvas(
                    modifier = Modifier.fillMaxSize(),
                    strokeSvgs = card.stroke_svgs,
                    isDotModeEnabled = isDotModeEnabled,
                    showHint = showHint,
                    hanziChar = card.hanzi,
                    onStrokeValidated = { isValid, progress, total ->
                        if (!isValid) {
                            // Register telemetry failed stroke tracking
                            viewModel.logTelemetry(
                                category = ErrorCategory.STROKE,
                                details = "Stroke validation failure at stroke index $progress for ${card.hanzi}"
                            )
                        } else {
                            if (progress >= total) {
                                Toast.makeText(context, "EXCELLENT STROKE WORK!", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    onResetTriggered = { cleanFunc ->
                        resetDrawing = cleanFunc
                    }
                )

                // Clear Overlay controls
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(12.dp)
                ) {
                    IconButton(
                        onClick = { resetDrawing?.invoke() },
                        modifier = Modifier
                            .size(36.dp)
                            .background(Color.White, RoundedCornerShape(0.dp))
                            .border(1.dp, Color.Black)
                    ) {
                        Icon(
                            Icons.Default.Refresh,
                            contentDescription = "Clear Canvas",
                            tint = Color.Black,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            // Actions (Hint Toggle + Dot FALLBACK mode switch)
            Column(
                modifier = Modifier.fillMaxWidth(0.9f),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Hint Button
                    Button(
                        onClick = {
                            if (showHint) viewModel.hideHint() else viewModel.revealHint()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(0.dp)),
                        shape = RoundedCornerShape(0.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (showHint) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent,
                            contentColor = MaterialTheme.colorScheme.primary
                        )
                    ) {
                        Text(
                            text = if (showHint) "HIDE HINT" else "REVEAL HINT",
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    // Dot Fallback Mode Button
                    Button(
                        onClick = { viewModel.toggleDotMode() },
                        modifier = Modifier
                            .weight(1f)
                            .border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(0.dp)),
                        shape = RoundedCornerShape(0.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isDotModeEnabled) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent,
                            contentColor = MaterialTheme.colorScheme.primary
                        )
                    ) {
                        Text(
                            text = if (isDotModeEnabled) "DISABLE DOTS" else "TRACING DOTS [DOT_MODE]",
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                // Rate recall scale
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "RATE YOUR RECALL",
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.outline,
                        fontWeight = FontWeight.Bold
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Fail
                        RecallButton(
                            rating = "FAIL",
                            interval = "1m",
                            modifier = Modifier.weight(1f),
                            containerColor = MaterialTheme.colorScheme.background,
                            contentColor = Color.Red,
                            onClick = { viewModel.evaluateSessionCard("FAIL") }
                        )
                        // Hard
                        RecallButton(
                            rating = "HARD",
                            interval = "2d",
                            modifier = Modifier.weight(1f),
                            containerColor = MaterialTheme.colorScheme.background,
                            contentColor = MaterialTheme.colorScheme.primary,
                            onClick = { viewModel.evaluateSessionCard("HARD") }
                        )
                        // Good
                        RecallButton(
                            rating = "GOOD",
                            interval = "4d",
                            modifier = Modifier.weight(1f),
                            containerColor = MaterialTheme.colorScheme.background,
                            contentColor = MaterialTheme.colorScheme.primary,
                            onClick = { viewModel.evaluateSessionCard("GOOD") }
                        )
                        // Easy
                        RecallButton(
                            rating = "EASY",
                            interval = "7d",
                            modifier = Modifier.weight(1f),
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            onClick = { viewModel.evaluateSessionCard("EASY") }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun RecallButton(
    rating: String,
    interval: String,
    modifier: Modifier,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit
) {
    Card(
        modifier = modifier
            .clip(RoundedCornerShape(0.dp))
            .clickable { onClick() }
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(0.dp)),
        colors = CardDefaults.cardColors(
            containerColor = containerColor,
            contentColor = contentColor
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(rating, fontSize = 11.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(2.dp))
            Text(interval, fontSize = 9.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.outline)
        }
    }
}

@Composable
fun SyntaxPracticeLayout(viewModel: HanziViewModel) {
    val assembled by viewModel.assembledSentence.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // Sentence objective
    val promptEn = "Construct the sentence: 'The book I bought is on the table.'"
    val targetChineseSequence = listOf("我", "买", "的", "书", "在", "桌子", "上")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // EN Prompt card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(0.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .padding(16.dp)
        ) {
            Column {
                Text(
                    text = "PROMPT (EN)",
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.outline,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "\"$promptEn\"",
                    fontSize = 15.sp,
                    fontStyle = FontStyle.Italic,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        // Assembled builder workspace drop zone
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 100.dp)
                .border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(0.dp))
                .padding(8.dp),
            contentAlignment = Alignment.Center
        ) {
            if (assembled.isEmpty()) {
                Text(
                    text = "TAP CHARACTERS BELOW TO CONSTRUCT",
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.outline,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    assembled.forEach { word ->
                        Box(
                            modifier = Modifier
                                .background(MaterialTheme.colorScheme.primary)
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                .border(1.dp, MaterialTheme.colorScheme.background)
                        ) {
                            Text(
                                word,
                                fontSize = 16.sp,
                                fontFamily = FontFamily.Serif,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                }
            }
        }

        // Selection Bank
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "CHARACTER BANK",
                fontSize = 9.sp,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.outline,
                fontWeight = FontWeight.Bold
            )

            val options = listOf("我", "买", "的", "书", "在", "桌子", "上")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                options.forEach { opt ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .clickable { viewModel.assembleWord(opt) }
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = opt,
                            fontSize = 18.sp,
                            fontFamily = FontFamily.Serif,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        // Validation trigger buttons
        Button(
            onClick = {
                val isCorrect = assembled == targetChineseSequence
                if (isCorrect) {
                    Toast.makeText(context, "SYNTAX MATCH COMPLETED! Session acc refreshed.", Toast.LENGTH_SHORT).show()
                    viewModel.logTelemetry(ErrorCategory.GRAMMAR, "Grammar validation passed")
                } else {
                    Toast.makeText(context, "ERROR DETECTED: Check word positioning coordinates.", Toast.LENGTH_SHORT).show()
                    viewModel.logTelemetry(ErrorCategory.GRAMMAR, "Grammar check failed for $assembled")
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(0.dp)),
            shape = RoundedCornerShape(0.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            )
        ) {
            Text(
                text = "VERIFY SEQUENCE",
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp
            )
        }

        Button(
            onClick = { viewModel.clearAssembledSentence() },
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(0.dp)),
            shape = RoundedCornerShape(0.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = Color.Transparent,
                contentColor = MaterialTheme.colorScheme.primary
            )
        ) {
            Text(
                text = "CLEAR BOARD",
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp
            )
        }
    }
}

// ----------------------------------------------------
// LIBRARY SCREEN & ENRICHMENT PIPELINE INTERFACES
// ----------------------------------------------------
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    viewModel: HanziViewModel,
    allRules: List<GrammarRule>,
    onOpenImportConsole: () -> Unit
) {
    val searchVal by viewModel.grammarSearchQuery.collectAsStateWithLifecycle()
    val activeFilter by viewModel.selectedHskFilter.collectAsStateWithLifecycle()
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Upper search and import actions
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "GRAMMAR_DATABASE",
                fontSize = 24.sp,
                fontWeight = FontWeight.Black,
                color = MaterialTheme.colorScheme.primary
            )

            IconButton(
                onClick = onOpenImportConsole,
                modifier = Modifier
                    .border(1.dp, MaterialTheme.colorScheme.primary)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Icon(
                    Icons.Default.Add,
                    contentDescription = "Import CSV data",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }

        // Quick input query text field
        TextField(
            value = searchVal,
            onValueChange = { viewModel.setGrammarSearch(it) },
            placeholder = { Text("Search by rule, particle, or formula keyword...", fontSize = 12.sp) },
            prefix = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(16.dp)) },
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(0.dp)),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent
            ),
            shape = RoundedCornerShape(0.dp),
            singleLine = true
        )

        // Segmented categories filter
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .border(2.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            val filters = listOf(null, 1, 2, 3)
            filters.forEach { value ->
                val label = if (value == null) "ALL" else "HSK $value"
                val isSelected = activeFilter == value
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { viewModel.setHskFilter(value) }
                        .background(if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent)
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // List rules
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(allRules) { rule ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(12.dp)
                ) {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "HSK ${rule.hsk_level}",
                                fontSize = 9.sp,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.outline,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                rule.id,
                                fontSize = 9.sp,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.outline
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = rule.rule_name,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        TagWidget("FORMULA: ${rule.formula}")
                        Spacer(modifier = Modifier.height(8.dp))
                        // Display applications with examples
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = rule.example_hanzi,
                                fontSize = 36.sp,
                                fontFamily = FontFamily.Serif,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Column {
                                Text(
                                    rule.example_en,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "Pinyin: ${rule.example_pinyin}",
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.outline
                                )
                            }
                        }
                    }
                }
            }

            item {
                Button(
                    onClick = {
                        Toast.makeText(context, "No further grammar structures available at this interval", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(0.dp)),
                    shape = RoundedCornerShape(0.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.Transparent,
                        contentColor = MaterialTheme.colorScheme.primary
                    )
                ) {
                    Text(
                        "LOAD MORE RECORDS",
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

// ----------------------------------------------------
// CSV IMPORT OVERLAY
// ----------------------------------------------------
@Composable
fun ImportConsole(
    onDismiss: () -> Unit,
    onConfirmImport: (String) -> Unit,
    progress: Int?,
    progressMsg: String
) {
    var rawInputText by remember { mutableStateOf("hanzi,pinyin,meaning\n天气,tiānqì,weather\n高,gāo,tall") }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.8f)),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.9f)
                .border(2.dp, Color.White),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                contentColor = MaterialTheme.colorScheme.primary
            ),
            shape = RoundedCornerShape(0.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "IMPORT_ENGINE",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                }

                // Specification details
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.background)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        .padding(8.dp)
                ) {
                    Column {
                        Text(
                            "REQUIRED HEADERS: hanzi, pinyin, meaning",
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            "Input CSV text below directly to trigger the Dual-Step Enrichment Pipeline. STEP A executes direct Gemini linguistic profiling, followed by STEP B single character stroke dictionary injection.",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            lineHeight = 14.sp
                        )
                    }
                }

                if (progress != null) {
                    // Display loading progress bar
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (progressMsg.isNotEmpty()) progressMsg else "PARSING & ENRICHING DATA... $progress%",
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                        LinearProgressIndicator(
                            progress = { progress / 100f },
                            modifier = Modifier.fillMaxWidth(),
                            color = Color.White,
                            trackColor = Color.DarkGray,
                        )
                    }
                } else {
                    OutlinedTextField(
                        value = rawInputText,
                        onValueChange = { rawInputText = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp),
                        textStyle = androidx.compose.ui.text.TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.primary
                        ),
                        placeholder = { Text("hanzi,pinyin,meaning\n...", fontSize = 11.sp, fontFamily = FontFamily.Monospace) }
                    )

                    Button(
                        onClick = { onConfirmImport(rawInputText) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, Color.White),
                        shape = RoundedCornerShape(0.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Text(
                            "EXECUTE__IMPORT",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

// ----------------------------------------------------
// ANALYTICS & STATS SCREEN (RADAR & HEATMAP COMPOSABLES)
// ----------------------------------------------------
@Composable
fun AnalyticsScreen(
    viewModel: HanziViewModel,
    onSelectChar: (String) -> Unit,
    onPracticeWeaknesses: () -> Unit
) {
    val telemetryLogs by viewModel.telemetryLogs.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Screen header
        item {
            Column {
                Text(
                    text = "METRIC_REPORT_ID: 2024_08_24",
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.outline,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "ANALYTICS",
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Black,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        // Activity log heatmap block
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(12.dp)
            ) {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "LEARNING_INTENSITY_MAP",
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "YEAR_2026",
                            fontSize = 9.sp,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.outline
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))

                    // Heatmap layout blocks
                    HeatmapBlockGrid()

                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("LESS", fontSize = 8.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.outline)
                        listOf(Color(0xFF2A2A2A), Color(0xFF6B6E70), Color(0xFFA5A9AC), Color.White).forEach { color ->
                            Box(modifier = Modifier.size(10.dp).background(color))
                        }
                        Text("MORE", fontSize = 8.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.outline)
                    }
                }
            }
        }

        // Skill Distribution Index Radar Custom Canvas & weakness index Row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Radar chart block
                Box(
                    modifier = Modifier
                        .weight(1.2f)
                        .aspectRatio(1f)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "SKILL_DISTRIBUTION_INDEX",
                            fontSize = 8.sp,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.outline,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        RadarCanvas(modifier = Modifier.size(110.dp))
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }

                // Weakness Vectors Info
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .aspectRatio(1f)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(8.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "WEAKNESS_VECTOR",
                            fontSize = 8.sp,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.outline,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Grammar & Syntax Decay",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(2.dp))

                        WeaknessWarningRow("Particle Error", "42%")
                        WeaknessWarningRow("Recall Decay", "-12%")
                    }
                }
            }
        }

        // Recent Acquisitions Grid
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .padding(8.dp)
                    ) {
                        Text(
                            text = "RECENT_CHARACTER_ACQUISITION",
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    // Grid of cells
                    val acquiredList = listOf("永", "学", "的", "不", "了", "被", "比", "和", "水", "道", "明", "力")
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        acquiredList.forEach { char ->
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                    .clickable { onSelectChar(char) },
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = char,
                                        fontSize = 20.sp,
                                        fontFamily = FontFamily.Serif,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = pinyinForChar(char),
                                        fontSize = 9.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = MaterialTheme.colorScheme.outline
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Practice weaknesses CTA
        item {
            Button(
                onClick = onPracticeWeaknesses,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(0.dp)),
                shape = RoundedCornerShape(0.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                contentPadding = PaddingValues(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "RECOMMENDED_FOCUS",
                            fontSize = 9.sp,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.6f),
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Practice Weaknesses",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                    Icon(
                        Icons.Default.ArrowForward,
                        contentDescription = "Practice",
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun WeaknessWarningRow(label: String, valText: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant)
            .background(MaterialTheme.colorScheme.background)
            .padding(6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Default.Warning, contentDescription = null, tint = Color.Yellow, modifier = Modifier.size(11.dp))
        Spacer(modifier = Modifier.width(4.dp))
        Text(label, fontSize = 10.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(valText, fontSize = 10.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
fun HeatmapBlockGrid() {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        val rows = 5
        val cols = 15
        val colors = listOf(Color(0xFF1C1B1B), Color(0xFF2A2A2A), Color(0xFF6B6E70), Color(0xFFA5A9AC), Color.White)

        for (r in 0 until rows) {
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                for (c in 0 until cols) {
                    val colorIndex = (r + c * 3) % colors.size
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .background(colors[colorIndex])
                    )
                }
            }
        }
    }
}

@Composable
fun RadarCanvas(modifier: Modifier) {
    Canvas(modifier = modifier) {
        val centerX = size.width / 2
        val centerY = size.height / 2
        val maxRadius = size.width / 2
        val numVertices = 5

        // Draw concentric webs representing radar boundaries
        val boundFactors = listOf(0.4f, 0.7f, 1.0f)
        boundFactors.forEach { factor ->
            val path = Path()
            val radius = maxRadius * factor
            for (i in 0 until numVertices) {
                val angleRad = Math.toRadians((i * 360f / numVertices - 90f).toDouble())
                val x = centerX + radius * cos(angleRad).toFloat()
                val y = centerY + radius * sin(angleRad).toFloat()
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            drawPath(path, Color(0xFF444748), style = Stroke(width = 1.dp.toPx()))
        }

        // Draw indices axises lines
        for (i in 0 until numVertices) {
            val angleRad = Math.toRadians((i * 360f / numVertices - 90f).toDouble())
            val x = centerX + maxRadius * cos(angleRad).toFloat()
            val y = centerY + maxRadius * sin(angleRad).toFloat()
            drawLine(Color(0xFF444748), Offset(centerX, centerY), Offset(x, y), strokeWidth = 1.dp.toPx())
        }

        // Draw active metrics value polygon (Mock indexes layout)
        val metricRatios = listOf(0.9f, 0.5f, 0.82f, 0.44f, 0.76f) // Recognition, Stroke, Grammar, Listening, Recall
        val metricPath = Path()
        for (i in 0 until numVertices) {
            val angleRad = Math.toRadians((i * 360f / numVertices - 90f).toDouble())
            val ratio = metricRatios[i]
            val radius = maxRadius * ratio
            val x = centerX + radius * cos(angleRad).toFloat()
            val y = centerY + radius * sin(angleRad).toFloat()
            if (i == 0) metricPath.moveTo(x, y) else metricPath.lineTo(x, y)
        }
        metricPath.close()

        drawPath(metricPath, Color(0x33FFFFFF))
        drawPath(metricPath, Color.White, style = Stroke(width = 1.5.dp.toPx()))
    }
}

fun pinyinForChar(char: String): String {
    return when (char) {
        "永" -> "Yǒng"
        "学" -> "Xué"
        "的" -> "De"
        "不" -> "Bù"
        "了" -> "Le"
        "被" -> "Bèi"
        "比" -> "Bǐ"
        "和" -> "Hé"
        "水" -> "Shuǐ"
        "道" -> "Dào"
        "明" -> "Míng"
        "力" -> "Lì"
        else -> "Zhō"
    }
}
