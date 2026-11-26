package com.wsscanner.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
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
        super.onCreate(savedInstanceState)
        setContent {
            val darkScheme = darkColorScheme(
                primary = Color(0xFF38BDF8),
                secondary = Color(0xFF22C55E),
                background = Color(0xFF0F172A),
                surface = Color(0xFF1E293B),
                onBackground = Color(0xFFF8FAFC),
                onSurface = Color(0xFFF8FAFC)
            )
            MaterialTheme(colorScheme = darkScheme) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        WindscribeScannerScreen()
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun WindscribeScannerScreen(vm: MainViewModel = viewModel()) {
    val state by vm.uiState.collectAsState()
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "اسکنر سرور و پروتکل وینداسکرایب",
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = state.statusMessage,
                modifier = Modifier.padding(12.dp),
                fontSize = 13.sp,
                color = Color(0xFFCBD5E1)
            )
        }

        if (state.servers.isEmpty()) {
            LoginCard(state = state, vm = vm)
        } else {
            ScannerControls(state = state, vm = vm)
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(state.workingResults) { item ->
                    ResultRow(item = item) {
                        copyToClipboard(
                            context,
                            "${item.node.country} - ${item.node.city} (${item.node.nick}) | ${item.protocol.label}:${item.port} | ${item.targetIp} (${item.latencyMs}ms)"
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LoginCard(state: MainUiState, vm: MainViewModel) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = state.username,
                onValueChange = vm::onUsernameChange,
                label = { Text("نام کاربری Windscribe") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = state.password,
                onValueChange = vm::onPasswordChange,
                label = { Text("رمز عبور") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = state.twoFaCode,
                onValueChange = vm::onTwoFaChange,
                label = { Text("کد 2FA (اختیاری)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            if (state.captchaBgBitmap != null) {
                Text("کپچای وینداسکرایب:", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(150.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.Black)
                ) {
                    val boxWidth = maxWidth
                    Image(
                        bitmap = state.captchaBgBitmap.asImageBitmap(),
                        contentDescription = "Captcha Background",
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier.fillMaxSize()
                    )
                    if (state.captchaSliderBitmap != null) {
                        Image(
                            bitmap = state.captchaSliderBitmap.asImageBitmap(),
                            contentDescription = "Captcha Slider",
                            modifier = Modifier
                                .offset(x = boxWidth * state.captchaSliderX * 0.8f, y = 24.dp)
                                .size(48.dp)
                        )
                    }
                }
                Slider(
                    value = state.captchaSliderX,
                    onValueChange = vm::onCaptchaSliderChange,
                    valueRange = 0f..1f
                )
                Button(
                    onClick = vm::submitCaptchaAndLogin,
                    enabled = !state.isLoading,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("تایید کپچا و ورود")
                }
            } else {
                Button(
                    onClick = vm::startLoginFlow,
                    enabled = !state.isLoading,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (state.isLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                    }
                    Text("ورود به اکانت و دریافت سرورها")
                }
            }

            HorizontalDivider(color = Color(0xFF334155))
            Text("یا تست سریع بدون ورود:", fontSize = 12.sp, color = Color(0xFF94A3B8))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { vm.quickLoadPublicServers(isPremium = false) },
                    enabled = !state.isLoading,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("سرورهای رایگان")
                }
                OutlinedButton(
                    onClick = { vm.quickLoadPublicServers(isPremium = true) },
                    enabled = !state.isLoading,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("همه سرورها (Pro)")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScannerControls(state: MainUiState, vm: MainViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ProtocolType.entries.forEach { proto ->
                val selected = proto in state.selectedProtocols
                FilterChip(
                    selected = selected,
                    onClick = { vm.toggleProtocol(proto) },
                    label = { Text(proto.label, fontSize = 12.sp) }
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = { if (state.isScanning) vm.stopScan() else vm.startScan() },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (state.isScanning) Color(0xFFEF4444) else MaterialTheme.colorScheme.primary
                )
            ) {
                Text(if (state.isScanning) "توقف اسکن" else "شروع اسکن سرورها (${state.servers.size})")
            }
        }

        if (state.totalProbes > 0) {
            val progress = state.completedProbes.toFloat() / state.totalProbes.toFloat()
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            Text(
                text = "پیشرفت: ${state.completedProbes} / ${state.totalProbes} | سالم: ${state.workingResults.size}",
                fontSize = 12.sp,
                color = Color(0xFF94A3B8)
            )
        }
    }
}

@Composable
private fun ResultRow(item: ProbeResult, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${item.node.country} — ${item.node.city} (${item.node.nick})",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp
                )
                Text(
                    text = "${item.protocol.label} • پورت ${item.port} • ${item.targetIp}",
                    fontSize = 12.sp,
                    color = Color(0xFF94A3B8)
                )
            }
            Text(
                text = "${item.latencyMs} ms",
                fontWeight = FontWeight.Bold,
                color = Color(0xFF22C55E),
                fontSize = 14.sp
            )
        }
    }
}

private fun copyToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("WindscribeServer", text))
    Toast.makeText(context, "مشخصات سرور کپی شد", Toast.LENGTH_SHORT).show()
}
