package app.lumen.launcher.system

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.widget.Toast

/**
 * Fragt mit dem Android-Dialog nach Fingerabdruck, Gesicht oder Geräte-PIN. Lumen sieht und speichert davon nichts.
 * Schützt nur das Öffnen über Lumen, nicht andere Wege in Android.
 */
object AppLock {
    fun available(context: Context): Boolean =
        context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true

    /** [onSuccess] läuft nur nach erfolgreicher Prüfung. Abbruch und Fehler öffnen nichts. */
    fun check(activity: Activity?, title: String, onSuccess: () -> Unit) {
        if (activity == null) return
        if (!available(activity)) {
            // Ohne Displaysperre gibt es nichts zu prüfen. Um sie zu entfernen, braucht man ohnehin die PIN.
            Toast.makeText(activity, "Ohne Displaysperre kann Lumen Apps nicht schützen", Toast.LENGTH_LONG).show()
            onSuccess()
            return
        }
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) = onSuccess()

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                val cancelled = errorCode == BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED ||
                    errorCode == BiometricPrompt.BIOMETRIC_ERROR_CANCELED
                if (!cancelled && errString != null) Toast.makeText(activity, errString, Toast.LENGTH_SHORT).show()
            }
        }
        runCatching {
            BiometricPrompt.Builder(activity)
                .setTitle(title)
                .apply {
                    if (Build.VERSION.SDK_INT >= 30) {
                        setAllowedAuthenticators(
                            BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
                        )
                    } else {
                        @Suppress("DEPRECATION")
                        setDeviceCredentialAllowed(true)
                    }
                }
                .build()
                .authenticate(CancellationSignal(), activity.mainExecutor, callback)
        }.onFailure { Toast.makeText(activity, "Prüfung gerade nicht möglich", Toast.LENGTH_SHORT).show() }
    }
}
