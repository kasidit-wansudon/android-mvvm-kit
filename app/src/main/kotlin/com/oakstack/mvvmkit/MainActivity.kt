package com.oakstack.mvvmkit

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.core.view.WindowCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.oakstack.mvvmkit.domain.SessionState
import com.oakstack.mvvmkit.domain.Theme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.serialization.Serializable

@Serializable data object LoginRoute
@Serializable data object ProfileRoute
@Serializable data object EditProfileRoute

private val LightColors = lightColorScheme(
    primary = Color(0xFF0B5E57), onPrimary = Color.White,
    secondaryContainer = Color(0xFFCDE8E3), onSecondaryContainer = Color(0xFF06312D),
    background = Color(0xFFF8FAF9), surface = Color(0xFFF8FAF9), surfaceContainer = Color(0xFFEBF0EE),
)
private val DarkColors = darkColorScheme(
    primary = Color(0xFF86D3C8), onPrimary = Color(0xFF06312D),
    secondaryContainer = Color(0xFF1F4A45), onSecondaryContainer = Color(0xFFCDE8E3),
    background = Color(0xFF0F1513), surface = Color(0xFF0F1513), surfaceContainer = Color(0xFF1A2321),
)

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            val model = hiltViewModel<AppViewModel>()
            val theme by model.theme.collectAsStateWithLifecycle()
            val dark = if (theme == Theme.System) isSystemInDarkTheme() else theme == Theme.Dark
            LaunchedEffect(dark) {
                WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = !dark
            }
            MaterialTheme(if (dark) DarkColors else LightColors) {
                Surface {
                    val session by model.session.collectAsStateWithLifecycle()
                    session?.let { Navigation(it) }
                }
            }
        }
    }
}

/**
 * No screen decides about the session. When it changes, for whatever reason and wherever the user is, the
 * whole back stack is replaced: nobody gets back to a profile after signing out.
 */
@Composable
private fun Navigation(session: SessionState) {
    val navigation = rememberNavController()
    val signedIn = session is SessionState.SignedIn
    val start = remember { if (signedIn) ProfileRoute else LoginRoute }

    NavHost(navigation, startDestination = start) {
        composable<LoginRoute> { LoginScreen(endedByServer = (session as? SessionState.SignedOut)?.byServer == true) }
        composable<ProfileRoute> { ProfileScreen(onEdit = { navigation.navigate(EditProfileRoute) { launchSingleTop = true } }) }
        composable<EditProfileRoute> { EditProfileScreen(onClose = { navigation.popBackStack(ProfileRoute, inclusive = false) }) }
    }

    LaunchedEffect(signedIn) {
        val atLogin = navigation.currentDestination?.hasRoute<LoginRoute>() == true
        if (signedIn == atLogin) {
            navigation.navigate(if (signedIn) ProfileRoute else LoginRoute) { popUpTo(navigation.graph.id) { inclusive = true } }
        }
    }
}
