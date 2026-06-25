package com.example

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.data.Contact
import com.example.ui.AppScreen
import com.example.ui.MainViewModel
import com.example.ui.theme.*
import kotlinx.coroutines.delay
import java.io.File

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    MainAppContent(viewModel)
                }
            }
        }
    }
}

@Composable
fun MainAppContent(viewModel: MainViewModel) {
    val context = LocalContext.current
    val currentScreen by viewModel.currentScreen.collectAsState()

    // Permissions state
    var hasPermissions by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        )
    }

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        hasPermissions = perms[Manifest.permission.RECORD_AUDIO] == true &&
                         perms[Manifest.permission.CALL_PHONE] == true
        if (!hasPermissions) {
            Toast.makeText(context, "الصلاحيات مطلوبة لتشغيل التطبيق والتعرف على بصمة الصوت", Toast.LENGTH_LONG).show()
        }
    }

    if (!hasPermissions) {
        PermissionRequestScreen {
            launcher.launch(
                arrayOf(
                    Manifest.permission.RECORD_AUDIO,
                    Manifest.permission.CALL_PHONE
                )
            )
        }
    } else {
        // Render screens based on currentState
        when (val screen = currentScreen) {
            is AppScreen.Main -> MainScreen(viewModel)
            is AppScreen.Calling -> CallingScreen(viewModel, screen.contact)
            is AppScreen.Settings -> SettingsScreen(viewModel)
            is AppScreen.AddEditContact -> AddEditContactScreen(viewModel, screen.contact)
        }
    }
}

// --- PERMISSION SCREEN ---

@Composable
fun PermissionRequestScreen(onRequest: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Decorative pulsing hand/voice illustration
        Box(
            modifier = Modifier
                .size(140.dp)
                .background(ElderPrimary.copy(alpha = 0.1f), shape = CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Mic,
                contentDescription = null,
                tint = ElderPrimary,
                modifier = Modifier.size(72.dp)
            )
        }

        Spacer(modifier = Modifier.height(32.dp))

        Text(
            text = "تطبيق سهل للاتصال",
            color = ElderText,
            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = "يحتاج التطبيق لصلاحيات الميكروفون لإجراء الأوامر الصوتية، وصلاحية الاتصال لتمكين الهاتف من الاتصال بأقاربك.",
            color = Color.White.copy(alpha = 0.8f),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 16.dp)
        )

        Spacer(modifier = Modifier.height(40.dp))

        Button(
            onClick = onRequest,
            colors = ButtonDefaults.buttonColors(containerColor = ElderPrimary),
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .testTag("grant_permissions_button")
        ) {
            Text(
                text = "السماح بالصلاحيات الآن",
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun TtsFeedbackVisualizer(amplitude: Float, isSearching: Boolean) {
    AnimatedVisibility(
        visible = isSearching,
        enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it }) + fadeOut()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(80.dp)
                .background(
                    color = FeedbackBarBackground,
                    shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
                )
                .padding(horizontal = 24.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Start
        ) {
            // TTS Waveform visualizer
            Row(
                modifier = Modifier.height(32.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val heights = listOf(0.4f, 1.0f, 0.75f, 0.35f)
                heights.forEachIndexed { idx, baseHeight ->
                    val barHeight = (baseHeight * 32.dp.value * (1f + amplitude * 0.5f)).coerceIn(8f, 32f).dp
                    Box(
                        modifier = Modifier
                            .width(6.dp)
                            .height(barHeight)
                            .background(ElderPrimary, shape = RoundedCornerShape(3.dp))
                    )
                }
            }

            Spacer(modifier = Modifier.width(16.dp))

            Text(
                text = "جارِ التعرّف على الصوت...",
                color = ElderPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Medium,
                style = androidx.compose.ui.text.TextStyle(
                    fontStyle = androidx.compose.ui.text.font.FontStyle.Italic
                )
            )
        }
    }
}

// --- MAIN SCREEN ---

@Composable
fun MainScreen(viewModel: MainViewModel) {
    val contacts by viewModel.contacts.collectAsState()
    val isSearching by viewModel.isVoiceSearching.collectAsState()
    val amplitude by viewModel.amplitude.collectAsState()

    // Pulse feedback animation
    val flashSuccess = remember { mutableStateOf(false) }
    val pulseFailed = remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.matchSuccessFlash.collect {
            flashSuccess.value = true
            delay(1000)
            flashSuccess.value = false
        }
    }

    LaunchedEffect(Unit) {
        viewModel.matchFailedPulse.collect {
            pulseFailed.value = true
            delay(1000)
            pulseFailed.value = false
        }
    }

    // Dynamic background color change for matching states
    val backgroundColor by animateColorAsState(
        targetValue = when {
            flashSuccess.value -> SafeGreen.copy(alpha = 0.3f)
            pulseFailed.value -> DangerRed.copy(alpha = 0.3f)
            isSearching -> ElderBackground.copy(alpha = 0.8f)
            else -> ElderBackground
        },
        animationSpec = tween(durationMillis = 300)
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(backgroundColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(bottom = if (isSearching) 90.dp else 20.dp) // Leave clean space for TTS bar when active
                .padding(horizontal = 20.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top Bar with Lock settings gear icon
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Settings Gear with supervisor lock
                LongPressSettingsButton(
                    onUnlock = {
                        viewModel.navigateTo(AppScreen.Settings)
                    }
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Large Contact Pictures Grid
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                if (contacts.isEmpty()) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.SupervisedUserCircle,
                            contentDescription = null,
                            tint = ElderGray,
                            modifier = Modifier.size(96.dp)
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = "اضغط مطولاً على الترس في الأعلى لإضافة جهات اتصال.",
                            color = ElderGray,
                            fontSize = 16.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 32.dp)
                        )
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        contentPadding = PaddingValues(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(contacts) { contact ->
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1.0f) // Square aspect ratio
                                    .clickable {
                                        viewModel.startDirectCall(contact)
                                    }
                                    .testTag("contact_card_${contact.id}"),
                                shape = RoundedCornerShape(40.dp), // 40px rounded corners
                                colors = CardDefaults.cardColors(containerColor = ElderSurface), // bg-[#49454F]
                                elevation = CardDefaults.cardElevation(defaultElevation = 12.dp) // shadow-xl
                            ) {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    ContactImage(
                                        imagePath = contact.imagePath,
                                        name = contact.name,
                                        modifier = Modifier.fillMaxSize(0.85f)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Speak now caption (or just rely on bottom bar, but keeping it small keeps UX friendly)
            AnimatedVisibility(
                visible = isSearching,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Text(
                    text = "تحدث الآن...",
                    color = ElderText,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Primary Voice Search Button (Huge white circle, green active border/state)
            Box(
                modifier = Modifier
                    .size(160.dp) // Massive circle (w-40 h-40 is 160.dp)
                    .graphicsLayer {
                        val scale = if (isSearching) 1f + amplitude * 0.25f else 1.0f
                        scaleX = scale
                        scaleY = scale
                    },
                contentAlignment = Alignment.Center
            ) {
                // Expanding background ripple circles during recording
                if (isSearching) {
                    val infiniteTransition = rememberInfiniteTransition(label = "ripple")
                    val rippleScale1 by infiniteTransition.animateFloat(
                        initialValue = 1f,
                        targetValue = 2.0f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(1200, easing = LinearEasing),
                            repeatMode = RepeatMode.Restart
                        ),
                        label = "ripple1"
                    )
                    val rippleAlpha1 by infiniteTransition.animateFloat(
                        initialValue = 0.6f,
                        targetValue = 0f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(1200, easing = LinearEasing),
                            repeatMode = RepeatMode.Restart
                        ),
                        label = "alpha1"
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = rippleScale1
                                scaleY = rippleScale1
                                alpha = rippleAlpha1
                            }
                            .background(Color.White.copy(alpha = 0.2f), shape = CircleShape)
                    )
                }

                // Core Button (White changes to Pale Green #B4E28B on click)
                Box(
                    modifier = Modifier
                        .size(130.dp)
                        .background(
                            if (isSearching) SafeGreen else Color.White,
                            shape = CircleShape
                        )
                        .clickable {
                            viewModel.toggleVoiceSearch()
                        }
                        .testTag("voice_search_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isSearching) Icons.Default.Stop else Icons.Default.Mic,
                        contentDescription = "ابدأ البحث الصوتي",
                        tint = if (isSearching) ElderBackground else Color(0xFF1C1B1F),
                        modifier = Modifier.size(72.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }

        // Bottom Confirmation Feedback (TTS Visualizer bar)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
        ) {
            TtsFeedbackVisualizer(amplitude = amplitude, isSearching = isSearching)
        }
    }
}

// --- LOCK SETTINGS BUTTON ---

@Composable
fun LongPressSettingsButton(onUnlock: () -> Unit) {
    var isPressing by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0f) }

    LaunchedEffect(isPressing) {
        if (isPressing) {
            val startTime = System.currentTimeMillis()
            val duration = 2500L // 2.5 seconds to unlock
            while (isPressing && progress < 1f) {
                val elapsed = System.currentTimeMillis() - startTime
                progress = (elapsed.toFloat() / duration).coerceIn(0f, 1f)
                if (progress >= 1f) {
                    onUnlock()
                    isPressing = false
                    progress = 0f
                }
                delay(30)
            }
        } else {
            progress = 0f
        }
    }

    Box(
        modifier = Modifier
            .size(72.dp)
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        isPressing = true
                        tryAwaitRelease()
                        isPressing = false
                    }
                )
            }
            .testTag("settings_gear_button"),
        contentAlignment = Alignment.Center
    ) {
        // Glowing progress circle
        CircularProgressIndicator(
            progress = { progress },
            modifier = Modifier.fillMaxSize(),
            color = ElderPrimary,
            trackColor = Color.White.copy(alpha = 0.05f),
            strokeWidth = 5.dp
        )

        Box(
            modifier = Modifier
                .size(52.dp)
                .background(ElderSurface, shape = CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Settings,
                contentDescription = "إعدادات المشرف",
                tint = if (isPressing) ElderPrimary else Color.White.copy(alpha = 0.8f),
                modifier = Modifier.size(28.dp)
            )
        }
    }
}

// --- CALLING SCREEN ---

@Composable
fun CallingScreen(viewModel: MainViewModel, contact: Contact) {
    // Elegant pulsing animation for background
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val alphaPulse by infiniteTransition.animateFloat(
        initialValue = 0.1f,
        targetValue = 0.4f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = EaseInOut),
            repeatMode = RepeatMode.Reverse
        ),
        label = "alpha"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ElderBackground)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        // Success Green Pulsing Overlay
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(SafeGreen.copy(alpha = alphaPulse))
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Spacer(modifier = Modifier.height(32.dp))

            // Calling Status Title (No text on main card, but calling screen provides huge voice visual confirmation)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "يتصل الآن بـ",
                    color = ElderGray,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = contact.name,
                    color = ElderWhite,
                    fontSize = 44.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
            }

            // Big Contact Image with pulsing ripple rings
            Box(
                modifier = Modifier.size(260.dp),
                contentAlignment = Alignment.Center
            ) {
                // Pulsing calling rings
                val scale1 by infiniteTransition.animateFloat(
                    initialValue = 1f,
                    targetValue = 1.4f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(2000, easing = LinearEasing),
                        repeatMode = RepeatMode.Restart
                    ),
                    label = "scale1"
                )
                val alphaRing1 by infiniteTransition.animateFloat(
                    initialValue = 0.8f,
                    targetValue = 0f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(2000, easing = LinearEasing),
                        repeatMode = RepeatMode.Restart
                    ),
                    label = "alphaRing1"
                )

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = scale1
                            scaleY = scale1
                            alpha = alphaRing1
                        }
                        .background(SafeGreen, shape = CircleShape)
                )

                ContactImage(
                    imagePath = contact.imagePath,
                    name = contact.name,
                    modifier = Modifier.size(200.dp)
                )
            }

            // Animated call audio wave
            Row(
                modifier = Modifier.height(40.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val numBars = 15
                for (i in 0 until numBars) {
                    val targetVal = 30f + (i * 7 % 5) * 10f
                    val duration = 600 + (i * 3 % 4) * 200
                    val barHeight by infiniteTransition.animateFloat(
                        initialValue = 8f,
                        targetValue = targetVal,
                        animationSpec = infiniteRepeatable(
                            animation = tween(duration, easing = EaseInOut),
                            repeatMode = RepeatMode.Reverse
                        ),
                        label = "bar_$i"
                    )
                    Box(
                        modifier = Modifier
                            .width(5.dp)
                            .height(barHeight.dp)
                            .background(SafeGreen, shape = RoundedCornerShape(3.dp))
                    )
                }
            }

            // Huge Red Hang Up Button
            Box(
                modifier = Modifier
                    .size(110.dp)
                    .background(DangerRed, shape = CircleShape)
                    .border(4.dp, Color.White.copy(alpha = 0.2f), CircleShape)
                    .clickable {
                        viewModel.endCall()
                    }
                    .testTag("hang_up_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.CallEnd,
                    contentDescription = "إنهاء المكالمة",
                    tint = Color.White,
                    modifier = Modifier.size(48.dp)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

// --- SETTINGS (SUPERVISOR SCREEN) ---

@Composable
fun SettingsScreen(viewModel: MainViewModel) {
    val contacts by viewModel.contacts.collectAsState()
    val sensitivity by viewModel.sensitivity.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ElderBackground)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(20.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "إدارة التطبيق (المشرف)",
                color = ElderText,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )

            IconButton(
                onClick = { viewModel.navigateTo(AppScreen.Main) },
                modifier = Modifier.background(ElderSurface, shape = CircleShape)
            ) {
                Icon(
                    imageVector = Icons.Default.ArrowBack,
                    contentDescription = "عودة",
                    tint = Color.White
                )
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Sensitivity Control Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = ElderSurface),
            shape = RoundedCornerShape(24.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "حساسية التعرف على الصوت",
                    color = ElderWhite,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(text = "أدق وأكثر صرامة", color = ElderGray, fontSize = 12.sp)
                    Text(text = "أسهل للمطابقة", color = ElderGray, fontSize = 12.sp)
                }
                Slider(
                    value = sensitivity.toFloat(),
                    onValueChange = { viewModel.setSensitivity(it.toInt()) },
                    valueRange = 1f..10f,
                    steps = 8,
                    colors = SliderDefaults.colors(
                        thumbColor = ElderPrimary,
                        activeTrackColor = ElderPrimary,
                        inactiveTrackColor = Color.White.copy(alpha = 0.1f)
                    ),
                    modifier = Modifier.testTag("sensitivity_slider")
                )
                Text(
                    text = "المستوى الحالي: $sensitivity (المستوى التلقائي الموصى به: 5)",
                    color = ElderPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Contacts list title and Add Button
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "قائمة جهات الاتصال (${contacts.size})",
                color = ElderWhite,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )

            Button(
                onClick = { viewModel.startAddContact() },
                colors = ButtonDefaults.buttonColors(containerColor = ElderPrimary),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.testTag("add_contact_button")
            ) {
                Icon(imageVector = Icons.Default.Add, contentDescription = null, tint = Color.White)
                Spacer(modifier = Modifier.width(4.dp))
                Text(text = "إضافة جهة", color = Color.White, fontWeight = FontWeight.Bold)
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Contact Items List
        Box(modifier = Modifier.weight(1f)) {
            if (contacts.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "لا توجد جهات اتصال بعد. اضغط على 'إضافة جهة' في الأعلى للبدء.",
                        color = ElderGray,
                        textAlign = TextAlign.Center,
                        fontSize = 14.sp
                    )
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(contacts) { contact ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = ElderSurface),
                            shape = RoundedCornerShape(20.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ContactImage(
                                    imagePath = contact.imagePath,
                                    name = contact.name,
                                    modifier = Modifier.size(60.dp)
                                )

                                Spacer(modifier = Modifier.width(16.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = contact.name,
                                        color = ElderWhite,
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (contact.phoneNumber.isNotEmpty()) {
                                        Text(
                                            text = contact.phoneNumber,
                                            color = ElderGray,
                                            fontSize = 14.sp
                                        )
                                    }
                                    Text(
                                        text = if (contact.audioPath != null) "بصمة الصوت مسجلة ✓" else "لا توجد بصمة صوت ⚠️",
                                        color = if (contact.audioPath != null) SafeGreen else ElderSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }

                                Row {
                                    IconButton(
                                        onClick = { viewModel.startEditContact(contact) },
                                        modifier = Modifier.background(Color.White.copy(alpha = 0.05f), CircleShape)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Edit,
                                            contentDescription = "تعديل",
                                            tint = ElderPrimary
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    IconButton(
                                        onClick = { viewModel.deleteContact(contact) },
                                        modifier = Modifier.background(DangerRed.copy(alpha = 0.1f), CircleShape)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Delete,
                                            contentDescription = "حذف",
                                            tint = DangerRed
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// --- ADD / EDIT CONTACT SCREEN ---

@Composable
fun AddEditContactScreen(viewModel: MainViewModel, existingContact: Contact?) {
    val context = LocalContext.current
    var name by remember { mutableStateOf(existingContact?.name ?: "") }
    var phoneNumber by remember { mutableStateOf(existingContact?.phoneNumber ?: "") }
    var selectedImageUri by remember { mutableStateOf<String?>(existingContact?.imagePath) }

    val isRecordingRef by viewModel.isRecordingReference.collectAsState()
    val amplitude by viewModel.amplitude.collectAsState()

    // Activity launchers for selecting image
    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let {
            selectedImageUri = it.toString()
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bitmap ->
        bitmap?.let {
            // Save bitmap to temp file
            try {
                val tempFile = File(context.cacheDir, "camera_temp_${System.currentTimeMillis()}.jpg")
                tempFile.outputStream().use { out ->
                    bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, out)
                }
                selectedImageUri = Uri.fromFile(tempFile).toString()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ElderBackground)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(20.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (existingContact == null) "إضافة جهة اتصال جديدة" else "تعديل جهة الاتصال",
                color = ElderText,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )

            IconButton(
                onClick = { viewModel.navigateTo(AppScreen.Settings) },
                modifier = Modifier.background(ElderSurface, shape = CircleShape)
            ) {
                Icon(
                    imageVector = Icons.Default.ArrowBack,
                    contentDescription = "إلغاء",
                    tint = Color.White
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.weight(1f)
        ) {
            item {
                // Inputs Section
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("الاسم بالكامل (سيقرأه الهاتف صوتياً)") },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ElderPrimary,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                        focusedLabelColor = ElderPrimary,
                        unfocusedLabelColor = ElderGray,
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("name_text_field"),
                    singleLine = true
                )
            }

            item {
                OutlinedTextField(
                    value = phoneNumber,
                    onValueChange = { phoneNumber = it },
                    label = { Text("رقم الهاتف (اختياري)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ElderPrimary,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                        focusedLabelColor = ElderPrimary,
                        unfocusedLabelColor = ElderGray,
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    ),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
            }

            // Photo assignment section
            item {
                Text(text = "صورة جهة الاتصال (بصرية فقط لكبار السن)", color = ElderWhite, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ContactImage(
                        imagePath = selectedImageUri,
                        name = if (name.isNotEmpty()) name else "👤",
                        modifier = Modifier.size(100.dp)
                    )

                    Spacer(modifier = Modifier.width(16.dp))

                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Button(
                            onClick = { cameraLauncher.launch(null) },
                            colors = ButtonDefaults.buttonColors(containerColor = ElderSurface),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(imageVector = Icons.Default.PhotoCamera, contentDescription = null, tint = ElderPrimary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("التقط صورة بالكاميرا", color = Color.White, fontSize = 13.sp)
                        }

                        Button(
                            onClick = { galleryLauncher.launch("image/*") },
                            colors = ButtonDefaults.buttonColors(containerColor = ElderSurface),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(imageVector = Icons.Default.PhotoLibrary, contentDescription = null, tint = ElderPrimary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("اختر من الاستوديو", color = Color.White, fontSize = 13.sp)
                        }
                    }
                }
            }

            // Quick illustration Avatars picker
            item {
                Text(text = "أو اختر رمزاً ملوناً جاهزاً سريعاً:", color = ElderGray, fontSize = 13.sp)
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val avatars = listOf("avatar_1", "avatar_2", "avatar_3", "avatar_4", "avatar_5", "avatar_6")
                    avatars.forEach { avatarId ->
                        val isSelected = selectedImageUri == avatarId
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clickable { selectedImageUri = avatarId }
                                .border(
                                    width = if (isSelected) 3.dp else 0.dp,
                                    color = if (isSelected) ElderPrimary else Color.Transparent,
                                    shape = CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            ProceduralAvatar(
                                styleName = avatarId,
                                initials = getInitials(if (name.isNotEmpty()) name else "👤").take(1),
                                modifier = Modifier.fillMaxSize(0.9f)
                            )
                        }
                    }
                }
            }

            // Voice Reference Section
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = ElderSurface),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "بصمة الصوت المرجعية (عينة واحدة فقط)",
                            color = ElderWhite,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                        Spacer(modifier = Modifier.height(12.dp))

                        // Voice Waveform visualizer while recording reference
                        if (isRecordingRef) {
                            Row(
                                modifier = Modifier.height(30.dp),
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val numBars = 15
                                for (i in 0 until numBars) {
                                    val barHeight = (amplitude * 100.dp.value * (1f - kotlin.math.abs(i - 7) / 7f)).coerceAtLeast(4f).dp
                                    Box(
                                        modifier = Modifier
                                            .width(4.dp)
                                            .height(barHeight)
                                            .background(ElderPrimary, shape = RoundedCornerShape(2.dp))
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                        }

                        // Recording controls
                        Button(
                            onClick = { viewModel.toggleRecordingReference() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isRecordingRef) DangerRed else SafeGreen
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.testTag("record_reference_button")
                        ) {
                            Icon(
                                imageVector = if (isRecordingRef) Icons.Default.Stop else Icons.Default.Mic,
                                contentDescription = null,
                                tint = Color.White
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isRecordingRef) "إيقاف التسجيل" else "ابدأ تسجيل الصوت الآن",
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // Play sample preview button
                        val hasRef = viewModel.hasRecordedReference()
                        Button(
                            onClick = { viewModel.playRecordedReference() },
                            enabled = hasRef && !isRecordingRef,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ElderPrimary,
                                disabledContainerColor = Color.White.copy(alpha = 0.05f)
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = if (hasRef) Color.White else ElderGray
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "استمع لتسجيل الاسم المرجعي",
                                color = if (hasRef) Color.White else ElderGray,
                                fontSize = 13.sp
                            )
                        }

                        if (!hasRef) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "⚠️ يجب تسجيل عينة صوتية للاسم لمطابقتها لاحقاً",
                                color = ElderSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // Save Controls
        Button(
            onClick = {
                if (name.isBlank()) {
                    Toast.makeText(context, "يرجى كتابة اسم جهة الاتصال", Toast.LENGTH_SHORT).show()
                    return@Button
                }
                if (!viewModel.hasRecordedReference()) {
                    Toast.makeText(context, "يرجى تسجيل العينة الصوتية المرجعية أولاً", Toast.LENGTH_SHORT).show()
                    return@Button
                }
                viewModel.saveContact(existingContact, name, phoneNumber, selectedImageUri)
            },
            colors = ButtonDefaults.buttonColors(containerColor = ElderPrimary),
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .testTag("save_contact_button")
        ) {
            Text(
                text = if (existingContact == null) "حفظ جهة الاتصال الجديدة" else "حفظ التعديلات",
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

// --- GENERAL COMPONENTS ---

@Composable
fun ContactImage(imagePath: String?, name: String, modifier: Modifier = Modifier) {
    if (imagePath == null) {
        ProceduralAvatar(styleName = "avatar_1", initials = getInitials(name), modifier = modifier)
    } else if (imagePath.startsWith("avatar_")) {
        ProceduralAvatar(styleName = imagePath, initials = getInitials(name), modifier = modifier)
    } else {
        val bitmap = remember(imagePath) {
            try {
                BitmapFactory.decodeFile(imagePath)
            } catch (e: Exception) {
                null
            }
        }
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = name,
                contentScale = ContentScale.Crop,
                modifier = modifier
                    .border(3.dp, Color.White.copy(alpha = 0.5f), CircleShape)
                    .clip(CircleShape)
            )
        } else {
            ProceduralAvatar(styleName = "avatar_1", initials = getInitials(name), modifier = modifier)
        }
    }
}

@Composable
fun ProceduralAvatar(styleName: String, initials: String, modifier: Modifier = Modifier) {
    val gradient = when (styleName) {
        "avatar_1" -> Brush.linearGradient(listOf(Color(0xFFD0BCFF), Color(0xFF381E72))) // Lavender to Deep Purple
        "avatar_2" -> Brush.linearGradient(listOf(Color(0xFFFFB4AB), Color(0xFF690005))) // Light Coral to Deep Red
        "avatar_3" -> Brush.linearGradient(listOf(Color(0xFFB4E28B), Color(0xFF00390A))) // Pale Green to Forest Green
        "avatar_4" -> Brush.linearGradient(listOf(Color(0xFFEADDFF), Color(0xFF21005D))) // Royal Lavender to Dark Indigo
        "avatar_5" -> Brush.linearGradient(listOf(Color(0xFFD0BCFF), Color(0xFF21005D))) // Pastel Purple to Midnight Violet
        "avatar_6" -> Brush.linearGradient(listOf(Color(0xFFFFB4AB), Color(0xFF381E72))) // Soft Salmon to Plum Purple
        else -> Brush.linearGradient(listOf(Color(0xFF938F99), Color(0xFF1C1B1F))) // Elegant Charcoal Mono
    }

    Box(
        modifier = modifier
            .background(gradient, shape = CircleShape)
            .border(3.dp, Color.White.copy(alpha = 0.4f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = initials,
            color = Color.White,
            fontSize = (modifier.toString().hashCode() % 10 + 26).coerceIn(24, 48).sp, // Adaptive scale
            fontWeight = FontWeight.Bold,
            style = LocalTextStyle.current.copy(
                shadow = Shadow(
                    color = Color.Black.copy(alpha = 0.4f),
                    offset = Offset(2f, 2f),
                    blurRadius = 6f
                )
            ),
            textAlign = TextAlign.Center
        )
    }
}

fun getInitials(name: String): String {
    if (name.isBlank()) return "👤"
    val parts = name.trim().split("\\s+".toRegex())
    return if (parts.size >= 2) {
        val first = parts[0].take(1)
        val second = parts[1].take(1)
        first + second
    } else {
        name.take(2)
    }
}
