package app.bitz.ui

import android.content.Context
import android.os.Build
import android.os.SystemClock
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import app.bitz.R
import app.bitz.data.Repo

/** App lock: fingerprint / face / device PIN, plus auto-lock after time in the background. */
object AppLock {
    var locked by mutableStateOf(false)
    private var backgroundAt = 0L

    private val authenticators: Int
        get() = if (Build.VERSION.SDK_INT >= 30) BIOMETRIC_STRONG or DEVICE_CREDENTIAL else BIOMETRIC_WEAK or DEVICE_CREDENTIAL

    fun available(ctx: Context): Boolean =
        BiometricManager.from(ctx).canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS

    fun onLaunch() { if (Repo.data.value.settings.appLock) locked = true }
    fun onBackground() { backgroundAt = SystemClock.elapsedRealtime() }
    fun onForeground() {
        val s = Repo.data.value.settings
        if (s.appLock && backgroundAt > 0 && SystemClock.elapsedRealtime() - backgroundAt > s.lockAfterSec * 1000L) locked = true
    }

    fun prompt(activity: FragmentActivity, title: String = "Unlock Bitz", onOk: () -> Unit) {
        val p = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { onOk() }
        })
        p.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setSubtitle("Use your fingerprint, face or screen lock")
                .setAllowedAuthenticators(authenticators)
                .build()
        )
    }
}

@Composable
fun LockScreen() {
    val activity = LocalContext.current as FragmentActivity
    val feel = rememberFeel()
    val unlock = { AppLock.prompt(activity) { feel.success(); AppLock.locked = false; Repo.log("Unlocked") } }
    LaunchedEffect(Unit) { unlock() }
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Image(painterResource(R.drawable.bitz_coin), null, Modifier.size(96.dp).rise())
            Text("Bitz is locked", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 20.dp))
            Text("Your balances stay hidden until you unlock.", style = MaterialTheme.typography.bodyMedium, color = extra.muted,
                modifier = Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(28.dp))
            PrimaryButton("Unlock", Modifier.fillMaxWidth()) { unlock() }
        }
    }
}
