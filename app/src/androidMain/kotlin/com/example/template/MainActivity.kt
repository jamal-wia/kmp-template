package com.example.template

import android.Manifest
import android.content.Context // feature:app-settings:line
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen // feature:splash-screen:line
import com.arkivanov.decompose.retainedComponent
import com.example.template.core.push.PushEventBus
import com.example.template.core.push.PushMessage
import com.example.template.core.settings.AppSettingsRepository // feature:app-settings:line
import com.example.template.core.settings.toLibrary // feature:app-settings:line
import com.example.template.navigation.RootLineNavigationConfig
import com.example.template.navigation.ScreenConfigRegistryHolder
import io.github.jamal_wia.decomposenavigator.RenderComponent
import io.github.jamal_wia.kmptoolkit.language.localizedContext // feature:app-settings:line
import org.koin.mp.KoinPlatform

/**
 * The one activity. Declares no `configChanges`: rotation, theme, font size and language recreate it,
 * and the root component survives through [retainedComponent]. State that must survive process death
 * lives in the components' saved state, never in fields of this class.
 */
class MainActivity : ComponentActivity() {

    /** A fresh identity per instance — see `App`'s `nativeComponentKey`. */
    private val nativeComponentKey: Any = Any()

    private val notificationPermission: ActivityResultLauncher<String> =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    // feature:app-settings:begin
    /** Locks the app language into this Activity's resources before anything inflates. */
    override fun attachBaseContext(newBase: Context) {
        val settings: AppSettingsRepository = KoinPlatform.getKoin().get()
        super.attachBaseContext(localizedContext(newBase, settings.language.value.toLibrary()))
    }
    // feature:app-settings:end

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen() // feature:splash-screen:line
        // Transparent scrims, and contrast enforcement off: the no-argument enableEdgeToEdge() leaves a
        // translucent band behind a three-button navigation bar. The bar icons are kmptoolkit's.
        enableEdgeToEdge(
            navigationBarStyle = SystemBarStyle.auto(lightScrim = Color.TRANSPARENT, darkScrim = Color.TRANSPARENT),
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        super.onCreate(savedInstanceState)

        // A push tapped on a cold start arrives in the launch intent. Only on a FRESH create: after a
        // recreation the retained root already reflects it.
        if (savedInstanceState == null) {
            deliverNotificationTap(intent)
            requestNotificationPermissionOnce()
        }

        val root: RenderComponent = retainedComponent { componentContext ->
            ScreenConfigRegistryHolder.createComponent(RootLineNavigationConfig, componentContext)
        }
        setContent { App(root = root, nativeComponentKey = nativeComponentKey) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        deliverNotificationTap(intent)
    }

    /** A notification posted by FCM carries its data as extras of the content intent. */
    private fun deliverNotificationTap(intent: Intent) {
        val extras: Bundle = intent.extras ?: return
        val data: Map<String, String> = extras.keySet()
            .filterNot { key: String -> key.startsWith("google.") || key.startsWith("gcm.") }
            .mapNotNull { key: String -> extras.getString(key)?.let { value: String -> key to value } }
            .toMap()
        if (data.isEmpty()) return
        KoinPlatform.getKoin().get<PushEventBus>().emit(PushMessage(data = data, wasTapped = true))
    }

    /**
     * Android 13+ shows no notification without this runtime permission. Asked once, at the first
     * launch; move the request to the moment the app explains why it needs notifications.
     */
    private fun requestNotificationPermissionOnce() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted: Boolean = ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}
