package `in`.balmitra.ai

import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.balmitra.ai.ui.*
import java.util.Locale

class MainActivity:ComponentActivity(){
    private val vm:AppViewModel by viewModels()
    override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);enableEdgeToEdge();setContent{
        val state by vm.state.collectAsStateWithLifecycle()
        val configuration=Configuration(LocalConfiguration.current).apply{setLocale(Locale.forLanguageTag(state.language))}
        val context=remember(state.language){createConfigurationContext(configuration)}
        CompositionLocalProvider(LocalContext provides context,LocalConfiguration provides configuration,LocalActivityResultRegistryOwner provides this){BalMitraTheme(state.language){BalMitraRoot(vm,state,this)}}
    }}
    override fun onResume(){super.onResume();vm.refresh()}
}
