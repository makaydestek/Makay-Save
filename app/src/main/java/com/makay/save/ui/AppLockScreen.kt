package com.makay.save.ui

import android.content.Context
import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.makay.save.security.AppLockManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Uygulama kilidi ekranı: PIN girişi + (etkinse) biyometrik doğrulama.
 * MakayCleaner'daki AppLockScreen akışıyla aynı: doğrulama başarılı olunca [onSuccess] çağrılır.
 */
@Composable
fun AppLockScreen(onSuccess: () -> Unit) {
    val context = LocalContext.current
    val manager = remember { AppLockManager(context) }
    val activity = context as? FragmentActivity
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var lockedRemaining by remember { mutableStateOf(manager.lockoutRemainingMs()) }

    // Kilit süresi dolunca sayaç güncellenir
    LaunchedEffect(lockedRemaining) {
        if (lockedRemaining > 0) {
            delay(500)
            lockedRemaining = manager.lockoutRemainingMs()
        }
    }

    fun tryBiometric() {
        if (activity == null || !manager.isBiometricEnabled()) return
        val managerBio = BiometricManager.from(context)
        val allowed = managerBio.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)
        if (allowed != BiometricManager.BIOMETRIC_SUCCESS) return
        runCatching {
            val prompt = BiometricPrompt(
                activity,
                androidx.core.content.ContextCompat.getMainExecutor(context),
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        manager.markUnlocked()
                        onSuccess()
                    }
                }
            )
            val info = BiometricPrompt.PromptInfo.Builder()
                .setTitle(com.makay.save.util.Lang.t("MakaySave kilidi", "MakaySave lock", context))
                .setSubtitle(com.makay.save.util.Lang.t("Biyometrik doğrulama ile aç", "Unlock with biometric verification", context))
                .setNegativeButtonText(com.makay.save.util.Lang.t("PIN kullan", "Use PIN", context))
                .build()
            prompt.authenticate(info)
        }
    }

    LaunchedEffect(Unit) { tryBiometric() }

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("🔒", style = MaterialTheme.typography.displaySmall)
            Spacer(Modifier.height(12.dp))
            Text(loc("MakaySave Kilitli", "MakaySave Locked"), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(
                tr("Devam etmek için PIN'inizi girin"),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(20.dp))
            OutlinedTextField(
                value = pin,
                onValueChange = { value ->
                    if (value.length <= 12 && value.all { it.isDigit() }) {
                        pin = value
                        error = null
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text(tr("PIN")) },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                shape = RoundedCornerShape(14.dp),
                enabled = lockedRemaining <= 0
            )
            if (error != null) {
                Spacer(Modifier.height(6.dp))
                Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(14.dp))
            PrimaryButton(
                text = if (lockedRemaining > 0) "Bekleyin (${(lockedRemaining / 1000)} sn)" else tr("Aç"),
                enabled = pin.length >= AppLockManager.MIN_PIN_LENGTH && lockedRemaining <= 0,
                onClick = {
                    if (manager.verifyPin(pin)) {
                        onSuccess()
                    } else {
                        error = tr("Hatalı PIN")
                        pin = ""
                        lockedRemaining = manager.lockoutRemainingMs()
                    }
                }
            )
            if (manager.isBiometricEnabled() && activity != null) {
                Spacer(Modifier.height(8.dp))
                SecondaryButton(text = loc("Biyometrik ile dene", "Try biometric"), onClick = { tryBiometric() }, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}
