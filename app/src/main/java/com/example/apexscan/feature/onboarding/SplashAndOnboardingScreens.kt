package com.example.apexscan.feature.onboarding

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.TextSnippet
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.apexscan.core.designsystem.PinEntryDialog
import com.example.apexscan.domain.model.ThemeMode
import com.example.apexscan.feature.home.ApexScanViewModel
import com.example.ui.theme.ApexBlue
import com.example.ui.theme.ApexCyan
import com.example.ui.theme.ApexSuccess
import com.example.ui.theme.ApexViolet
import com.example.ui.theme.DarkBackground
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun SplashScreen(
    onboardingCompleted: Boolean,
    onFinished: (Boolean) -> Unit
) {
    LaunchedEffect(onboardingCompleted) {
        delay(900)
        onFinished(onboardingCompleted)
    }

    val infiniteTransition = rememberInfiniteTransition(label = "splash_scan")
    val beamProgress by infiniteTransition.animateFloat(
        initialValue = 0.15f,
        targetValue = 0.85f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "beam"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(DarkBackground, Color(0xFF101D38), DarkBackground)
                )
            )
            .testTag("splash_screen"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier.size(120.dp),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_apexscan_logo),
                    contentDescription = "ApexScan Logo",
                    modifier = Modifier
                        .size(96.dp)
                        .clip(RoundedCornerShape(24.dp))
                )
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val y = size.height * beamProgress
                    drawLine(
                        brush = Brush.horizontalGradient(
                            listOf(Color.Transparent, ApexCyan, Color.Transparent)
                        ),
                        start = Offset(12f, y),
                        end = Offset(size.width - 12f, y),
                        strokeWidth = 4f,
                        cap = StrokeCap.Round
                    )
                }
            }
            Spacer(Modifier.height(22.dp))
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.displaySmall,
                color = Color.White,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.app_tagline),
                style = MaterialTheme.typography.titleSmall,
                color = ApexCyan
            )
        }
    }
}

private data class OnboardingSlide(
    val title: String,
    val body: String,
    val badge: String,
    val icon: ImageVector,
    val accent: Color
)

@Composable
fun OnboardingScreen(
    viewModel: ApexScanViewModel,
    currentTheme: ThemeMode,
    onDone: () -> Unit
) {
    val slides = listOf(
        OnboardingSlide(
            title = stringResource(R.string.onboarding_slide1_title),
            body = stringResource(R.string.onboarding_slide1_body),
            badge = "REAL-TIME CV ENGINE",
            icon = Icons.Filled.DocumentScanner,
            accent = ApexBlue
        ),
        OnboardingSlide(
            title = stringResource(R.string.onboarding_slide2_title),
            body = stringResource(R.string.onboarding_slide2_body),
            badge = "ON-DEVICE OCR & PDF",
            icon = Icons.Filled.TextSnippet,
            accent = ApexViolet
        ),
        OnboardingSlide(
            title = stringResource(R.string.onboarding_slide3_title),
            body = stringResource(R.string.onboarding_slide3_body),
            badge = "100% OFFLINE & PRIVATE",
            icon = Icons.Filled.Shield,
            accent = ApexSuccess
        )
    )

    val pagerState = rememberPagerState(pageCount = { slides.size })
    val scope = rememberCoroutineScope()
    var cameraGranted by remember { mutableStateOf(false) }
    var notifGranted by remember { mutableStateOf(false) }
    var showPinDialog by remember { mutableStateOf(false) }

    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> cameraGranted = granted }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> notifGranted = granted }

    if (showPinDialog) {
        PinEntryDialog(
            title = "Set Vault PIN",
            subtitle = "Create a 4–8 digit PIN stored securely via salted PBKDF2 hashing.",
            onSubmit = { pin ->
                if (viewModel.configurePin(pin)) {
                    showPinDialog = false
                }
            },
            onDismiss = { showPinDialog = false }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .testTag("onboarding_screen")
    ) {
        // Top row: Logo + Skip
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painter = painterResource(id = R.drawable.ic_apexscan_logo),
                    contentDescription = null,
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(8.dp))
                )
                Spacer(Modifier.width(10.dp))
                Text("ApexScan", style = MaterialTheme.typography.titleMedium)
            }
            TextButton(
                onClick = {
                    viewModel.completeOnboarding()
                    onDone()
                },
                modifier = Modifier.testTag("onboarding_skip_button")
            ) {
                Text(stringResource(R.string.onboarding_skip))
            }
        }

        HorizontalPager(
            state = pagerState,
            modifier = Modifier.weight(1f)
        ) { pageIdx ->
            val slide = slides[pageIdx]
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                // Distinctive technical wireframe hero illustration
                Box(
                    modifier = Modifier
                        .size(210.dp)
                        .clip(RoundedCornerShape(32.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    slide.accent.copy(alpha = 0.16f),
                                    ApexCyan.copy(alpha = 0.08f)
                                )
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize().padding(22.dp)) {
                        val stroke = Stroke(width = 5f, cap = StrokeCap.Round)
                        val w = size.width
                        val h = size.height
                        val len = 28f
                        // Four scanner reticle brackets
                        drawLine(slide.accent, Offset(0f, 0f), Offset(len, 0f), strokeWidth = 6f, cap = StrokeCap.Round)
                        drawLine(slide.accent, Offset(0f, 0f), Offset(0f, len), strokeWidth = 6f, cap = StrokeCap.Round)
                        drawLine(slide.accent, Offset(w, 0f), Offset(w - len, 0f), strokeWidth = 6f, cap = StrokeCap.Round)
                        drawLine(slide.accent, Offset(w, 0f), Offset(w, len), strokeWidth = 6f, cap = StrokeCap.Round)
                        drawLine(slide.accent, Offset(0f, h), Offset(len, h), strokeWidth = 6f, cap = StrokeCap.Round)
                        drawLine(slide.accent, Offset(0f, h), Offset(0f, h - len), strokeWidth = 6f, cap = StrokeCap.Round)
                        drawLine(slide.accent, Offset(w, h), Offset(w - len, h), strokeWidth = 6f, cap = StrokeCap.Round)
                        drawLine(slide.accent, Offset(w, h), Offset(w, h - len), strokeWidth = 6f, cap = StrokeCap.Round)
                        drawRoundRect(
                            color = slide.accent.copy(alpha = 0.25f),
                            topLeft = Offset(24f, 24f),
                            size = Size(w - 48f, h - 48f),
                            cornerRadius = CornerRadius(18f, 18f),
                            style = stroke
                        )
                    }
                    Icon(
                        imageVector = slide.icon,
                        contentDescription = null,
                        tint = slide.accent,
                        modifier = Modifier.size(64.dp)
                    )
                }

                Spacer(Modifier.height(24.dp))
                Surface(
                    shape = RoundedCornerShape(99.dp),
                    color = slide.accent.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = slide.badge,
                        style = MaterialTheme.typography.labelSmall,
                        color = slide.accent,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    text = slide.title,
                    style = MaterialTheme.typography.headlineMedium,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = slide.body,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                // On final slide, offer optional quick setup: Theme, Camera, Notifications, Vault PIN
                if (pageIdx == slides.lastIndex) {
                    Spacer(Modifier.height(20.dp))
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilterChip(
                                    selected = currentTheme == ThemeMode.LIGHT,
                                    onClick = { viewModel.setThemeMode(ThemeMode.LIGHT) },
                                    label = { Text("Light") },
                                    leadingIcon = { Icon(Icons.Filled.LightMode, null, Modifier.size(16.dp)) },
                                    modifier = Modifier.weight(1f)
                                )
                                FilterChip(
                                    selected = currentTheme == ThemeMode.DARK,
                                    onClick = { viewModel.setThemeMode(ThemeMode.DARK) },
                                    label = { Text("Dark") },
                                    leadingIcon = { Icon(Icons.Filled.DarkMode, null, Modifier.size(16.dp)) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { cameraLauncher.launch(Manifest.permission.CAMERA) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        if (cameraGranted) Icons.Filled.Check else Icons.Filled.CameraAlt,
                                        null,
                                        Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (cameraGranted) "Camera OK" else "Camera", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = { showPinDialog = true },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Filled.Fingerprint, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (viewModel.isPinConfigured()) "PIN Set" else "Vault PIN", maxLines = 1)
                                }
                            }
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                OutlinedButton(
                                    onClick = { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(
                                        if (notifGranted) Icons.Filled.Check else Icons.Filled.Notifications,
                                        null,
                                        Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (notifGranted) "Notifications Enabled" else "Optional: Backup Notifications")
                                }
                            }
                        }
                    }
                }
            }
        }

        // Page indicator dots
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            repeat(slides.size) { i ->
                val active = pagerState.currentPage == i
                Box(
                    modifier = Modifier
                        .padding(horizontal = 4.dp)
                        .height(8.dp)
                        .width(if (active) 28.dp else 8.dp)
                        .clip(CircleShape)
                        .background(
                            if (active) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outlineVariant
                        )
                )
            }
        }

        Button(
            onClick = {
                if (pagerState.currentPage < slides.lastIndex) {
                    scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                } else {
                    viewModel.completeOnboarding()
                    onDone()
                }
            },
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("onboarding_primary_button")
        ) {
            Text(
                text = if (pagerState.currentPage < slides.lastIndex) {
                    stringResource(R.string.onboarding_next)
                } else {
                    stringResource(R.string.onboarding_get_started)
                },
                style = MaterialTheme.typography.titleSmall
            )
        }
    }
}
