package com.flightylite.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.flightylite.app.R
import kotlinx.coroutines.launch

private val SettingsBg = Color(0xFFF2F2F7)
private val SettingsCard = Color(0xFFFFFFFF)
private val SettingsInk = Color(0xFF000000)
private val SettingsSecondary = Color(0xFF8E8E93)
private val SettingsHairline = Color(0xFFE5E5EA)
private val SettingsBlue = Color(0xFF0A84FF)
private val SettingsGreen = Color(0xFF34C759)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    fcmToken: String,
    aeroApiKey: String,
    githubToken: String,
    statusMessage: String?,
    onDismissMessage: () -> Unit,
    onSaveApiKey: (String) -> Unit,
    onSaveGitHubToken: (String) -> Unit,
    onSendTestNotification: () -> Unit,
    onClearAlerts: () -> Unit = {},
    onBackClick: () -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var apiKeyDraft by remember(aeroApiKey) { mutableStateOf(aeroApiKey) }
    var githubTokenDraft by remember(githubToken) { mutableStateOf(githubToken) }

    LaunchedEffect(statusMessage) {
        if (!statusMessage.isNullOrBlank()) {
            snackbarHostState.showSnackbar(statusMessage)
            onDismissMessage()
        }
    }

    Scaffold(
        containerColor = SettingsBg,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = SettingsBg,
                    titleContentColor = SettingsInk
                ),
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(SettingsCard),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back",
                                tint = SettingsInk,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                },
                title = {
                    Text(
                        text = "Settings",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = SettingsInk
                    )
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // FCM Registration Token
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = SettingsCard
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Text(
                            text = "FCM Registration Token",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = SettingsInk
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Copy this token into your GitHub repository secret (FCM_DEVICE_TOKEN) so the poller can send push alerts to this phone.",
                            fontSize = 14.sp,
                            color = SettingsSecondary
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(SettingsBg, RoundedCornerShape(12.dp))
                                .padding(12.dp)
                        ) {
                            Text(
                                text = fcmToken.ifBlank { "Waiting for Firebase token (add app/google-services.json and launch on a device with Play Services)." },
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                color = SettingsInk
                            )
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                        Button(
                            onClick = {
                                if (fcmToken.isNotBlank()) {
                                    clipboard.setText(AnnotatedString(fcmToken))
                                    scope.launch {
                                        snackbarHostState.showSnackbar("FCM token copied to clipboard.")
                                    }
                                }
                            },
                            enabled = fcmToken.isNotBlank(),
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SettingsBlue,
                                contentColor = Color.White
                            )
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Copy Token", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            // Optional AirLabs API Key
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = SettingsCard
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Text(
                            text = stringResource(R.string.airlabs_api_key_title),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = SettingsInk
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.airlabs_api_key_description),
                            fontSize = 14.sp,
                            color = SettingsSecondary
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        OutlinedTextField(
                            value = apiKeyDraft,
                            onValueChange = { apiKeyDraft = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text(stringResource(R.string.airlabs_api_key_label)) },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = SettingsBg,
                                unfocusedContainerColor = SettingsBg,
                                focusedBorderColor = SettingsBlue,
                                unfocusedBorderColor = SettingsHairline,
                                focusedTextColor = SettingsInk,
                                unfocusedTextColor = SettingsInk,
                                focusedLabelColor = SettingsBlue,
                                unfocusedLabelColor = SettingsSecondary
                            )
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        OutlinedButton(
                            onClick = { onSaveApiKey(apiKeyDraft) },
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = SettingsBlue
                            )
                        ) {
                            Text("Save API Key", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            // Optional GitHub Sync Token
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = SettingsCard
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Text(
                            text = "GitHub Sync Token (Optional)",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = SettingsInk
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Lets the app add new flights directly to backend-poller/flights.json on GitHub. Stored locally on this device.",
                            fontSize = 14.sp,
                            color = SettingsSecondary
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        OutlinedTextField(
                            value = githubTokenDraft,
                            onValueChange = { githubTokenDraft = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Personal Access Token") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = SettingsBg,
                                unfocusedContainerColor = SettingsBg,
                                focusedBorderColor = SettingsBlue,
                                unfocusedBorderColor = SettingsHairline,
                                focusedTextColor = SettingsInk,
                                unfocusedTextColor = SettingsInk,
                                focusedLabelColor = SettingsBlue,
                                unfocusedLabelColor = SettingsSecondary
                            )
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        OutlinedButton(
                            onClick = { onSaveGitHubToken(githubTokenDraft) },
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = SettingsBlue
                            )
                        ) {
                            Text("Save", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            // Test Notification Checklist
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = SettingsCard
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Text(
                            text = "Send Test Notification",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = SettingsInk
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        ChecklistRow("1. Grant notification permission on Android 13+.")
                        ChecklistRow("2. Verify high-priority channel 'flight_alerts' vibrates.")
                        ChecklistRow("3. Tap the alert to open flight details & alert history.")
                        Spacer(modifier = Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = onSendTestNotification,
                                shape = RoundedCornerShape(999.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = SettingsGreen,
                                    contentColor = Color.White
                                )
                            ) {
                                Icon(Icons.Rounded.NotificationsActive, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Send Test Alert", fontWeight = FontWeight.SemiBold)
                            }
                            Button(
                                onClick = onClearAlerts,
                                shape = RoundedCornerShape(999.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFFFF3B30).copy(alpha = 0.12f),
                                    contentColor = Color(0xFFFF3B30)
                                )
                            ) {
                                Text("Clear Alerts", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChecklistRow(text: String) {
    Row(modifier = Modifier.padding(vertical = 2.dp)) {
        Text(
            text = text,
            fontSize = 14.sp,
            color = SettingsSecondary
        )
    }
}
