package com.wsscanner.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.wsscanner.app.model.ProbeResult
import com.wsscanner.app.model.ProtocolType
import com.wsscanner.app.ui.MainUiState
import com.wsscanner.app.ui.MainViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            val darkScheme = darkColorScheme(
                primary = Color(0xFF38BDF8),
                onPrimary = Color(0xFF082F49),
                secondary = Color(0xFF22C55E),
                background = Color(0xFF0B1120),
                surface = Color(0xFF162033),
                surfaceVariant = Color(0xFF1E293B),
                onBackground = Color(0xFFF8FAFC),
                onSurface = Color(0xFFF8FAFC)
            )
            MaterialTheme(colorScheme = darkScheme) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background
                    ) {
                        WindscribeScannerScreen()
                    }
                }
            }
        }
    }
}

@Composable
fun WindscribeScannerScreen(vm: MainViewModel = viewModel()) {
    val state by vm.uiState.collectAsState()
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Sleek Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFF0284C7), Color(0xFF22C55E))
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Radar,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Column {
                    Text(
                        text = "تستر وینداسکرایب",
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFF8FAFC)
                    )
                    Text(
                        text = "اسکن هوشمند سرور و پروتکل",
                        fontSize = 12.sp,
                        color = Color(0xFF94A3B8)
                    )
                }
            }
            if (state.servers.isNotEmpty()) {
                FilledTonalIconButton(onClick = vm::resetToLogin) {
                    Icon(Icons.Rounded.Logout, contentDescription = "بازگشت")
                }
            }
        }

        // Status Banner
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, Color(0xFF26354F)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = if (state.isScanning) Icons.Rounded.Sync else Icons.Rounded.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = state.statusMessage,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = Color(0xFFCBD5E1)
                )
            }
        }

        if (state.servers.isEmpty()) {
            LoginCard(state = state, vm = vm, modifier = Modifier.weight(1f))
        } else {
            ScannerControls(state = state, vm = vm)

            val filtered = remember(state.workingResults, state.searchQuery) {
                val q = state.searchQuery.trim().lowercase()
                if (q.isEmpty()) state.workingResults
                else state.workingResults.filter {
                    it.node.country.lowercase().contains(q) ||
                        it.node.city.lowercase().contains(q) ||
                        it.protocol.label.lowercase().contains(q)
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 12.dp)
            ) {
                items(filtered) { item ->
                    ResultRow(
                        item = item,
                        onCopy = {
                            copyToClipboard(
                                context,
                                "${item.node.country} - ${item.node.city} (${item.node.nick}) | ${item.protocol.label}:${item.port} | ${item.targetIp}"
                            )
                        },
                        onOpenWindscribe = {
                            copyToClipboard(
                                context,
                                "${item.node.country} - ${item.node.city} | ${item.protocol.label}:${item.port}"
                            )
                            openWindscribeApp(context)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun LoginCard(state: MainUiState, vm: MainViewModel, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, Color(0xFF26354F)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = state.username,
                    onValueChange = vm::onUsernameChange,
                    label = { Text("نام کاربری Windscribe") },
                    leadingIcon = { Icon(Icons.Rounded.Person, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = state.password,
                    onValueChange = vm::onPasswordChange,
                    label = { Text("رمز عبور") },
                    leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = state.twoFaCode,
                    onValueChange = vm::onTwoFaChange,
                    label = { Text("کد 2FA (اختیاری)") },
                    leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                if (state.captchaBgBitmap != null) {
                    val bgBitmap = state.captchaBgBitmap
                    val aspect = (bgBitmap.width.toFloat() / bgBitmap.height.toFloat()).coerceIn(1.2f, 3.0f)
                    val topRatio = ((state.captchaChallenge?.topY ?: 40).toFloat() / bgBitmap.height.toFloat()).coerceIn(0f, 0.75f)
                    val sliderRatio = (state.captchaSliderBitmap?.width?.toFloat() ?: 60f) / bgBitmap.width.toFloat()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "پازل را با اسلایدر تراز کنید:",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = Color(0xFFE2E8F0)
                        )
                        TextButton(onClick = vm::startLoginFlow, enabled = !state.isLoading) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("کپچای جدید", fontSize = 12.sp)
                        }
                    }

                    // Force LTR for puzzle image + slider so X=0 is always Left and X=1 is always Right
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(aspect)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.Black)
                        ) {
                            val boxW = maxWidth
                            val boxH = maxHeight
                            val pieceW = boxW * sliderRatio
                            val offsetX = (boxW - pieceW) * state.captchaSliderX
                            val offsetY = boxH * topRatio

                            Image(
                                bitmap = bgBitmap.asImageBitmap(),
                                contentDescription = "Captcha Background",
                                contentScale = ContentScale.FillBounds,
                                modifier = Modifier.fillMaxSize()
                            )
                            if (state.captchaSliderBitmap != null) {
                                Image(
                                    bitmap = state.captchaSliderBitmap.asImageBitmap(),
                                    contentDescription = "Captcha Slider",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .offset(x = offsetX, y = offsetY)
                                        .width(pieceW)
                                )
                            }
                        }

                        Slider(
                            value = state.captchaSliderX,
                            onValueChange = vm::onCaptchaSliderChange,
                            valueRange = 0f..1f,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Button(
                        onClick = vm::submitCaptchaAndLogin,
                        enabled = !state.isLoading,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                    ) {
                        if (state.isLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                            Spacer(Modifier.width(8.dp))
                        }
                        Text("تایید کپچا و ورود", fontWeight = FontWeight.Bold)
                    }
                } else {
                    Button(
                        onClick = vm::startLoginFlow,
                        enabled = !state.isLoading,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                    ) {
                        if (state.isLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                            Spacer(Modifier.width(8.dp))
                        }
                        Text("ورود به اکانت و دریافت سرورها", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Quick Test Card (separate card so buttons are NEVER squished)
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, Color(0xFF26354F)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "تست سریع بدون نیاز به ورود:",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color(0xFF94A3B8)
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = { vm.quickLoadPublicServers(isPremium = false) },
                        enabled = !state.isLoading,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Text("سرورهای رایگان", fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    FilledTonalButton(
                        onClick = { vm.quickLoadPublicServers(isPremium = true) },
                        enabled = !state.isLoading,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Text("همه سرورها (Pro)", fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScannerControls(state: MainUiState, vm: MainViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ProtocolType.entries.forEach { proto ->
                val selected = proto in state.selectedProtocols
                FilterChip(
                    selected = selected,
                    onClick = { vm.toggleProtocol(proto) },
                    leadingIcon = if (selected) {
                        { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    } else null,
                    label = { Text(proto.label, fontSize = 12.sp) },
                    shape = RoundedCornerShape(10.dp)
                )
            }
        }

        Button(
            onClick = { if (state.isScanning) vm.stopScan() else vm.startScan() },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (state.isScanning) Color(0xFFEF4444) else MaterialTheme.colorScheme.primary
            )
        ) {
            Icon(
                imageVector = if (state.isScanning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                contentDescription = null
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (state.isScanning) "توقف اسکن" else "شروع اسکن (${state.servers.size} سرور)",
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )
        }

        if (state.totalProbes > 0) {
            val progress = (state.completedProbes.toFloat() / state.totalProbes.toFloat()).coerceIn(0f, 1f)
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "تست‌شده: ${state.completedProbes} از ${state.totalProbes}",
                    fontSize = 12.sp,
                    color = Color(0xFF94A3B8)
                )
                Text(
                    text = "سالم: ${state.workingResults.size}",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF22C55E)
                )
            }
        }

        if (state.workingResults.isNotEmpty()) {
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = vm::onSearchQueryChange,
                placeholder = { Text("فیلتر کشور، شهر یا پروتکل...") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun ResultRow(
    item: ProbeResult,
    onCopy: () -> Unit,
    onOpenWindscribe: () -> Unit
) {
    val pingColor = when {
        item.latencyMs < 250 -> Color(0xFF22C55E)
        item.latencyMs < 600 -> Color(0xFFFACC15)
        else -> Color(0xFFFB923C)
    }

    Surface(
        onClick = onCopy,
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, Color(0xFF26354F)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "${item.node.country} — ${item.node.city}",
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = Color(0xFFF8FAFC),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${item.protocol.label} • پورت ${item.port} • ${item.targetIp}",
                    fontSize = 12.sp,
                    color = Color(0xFF94A3B8),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    color = pingColor.copy(alpha = 0.15f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = "${item.latencyMs} ms",
                        fontWeight = FontWeight.Bold,
                        color = pingColor,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                IconButton(
                    onClick = onOpenWindscribe,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.OpenInNew,
                        contentDescription = "باز کردن وینداسکرایب",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

private fun copyToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("WindscribeServer", text))
    Toast.makeText(context, "مشخصات سرور کپی شد", Toast.LENGTH_SHORT).show()
}

private fun openWindscribeApp(context: Context) {
    val intent: Intent? = context.packageManager.getLaunchIntentForPackage("com.windscribe.vpn")
    if (intent != null) {
        context.startActivity(intent)
    } else {
        Toast.makeText(context, "اپلیکیشن اصلی Windscribe روی گوشی نصب نیست", Toast.LENGTH_SHORT).show()
    }
}
