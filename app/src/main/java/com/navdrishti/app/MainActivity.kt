package com.navdrishti.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.navdrishti.app.ui.NavDrishtiScreen
import com.navdrishti.app.ui.theme.NavDrishtiTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            NavDrishtiTheme {
                val activity = this
                var hasCamera by androidx.compose.runtime.remember {
                    mutableStateOf(
                        ContextCompat.checkSelfPermission(
                            activity, Manifest.permission.CAMERA
                        ) == PackageManager.PERMISSION_GRANTED
                    )
                }
                val launcher = androidx.activity.compose.rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { granted -> hasCamera = granted }

                androidx.compose.runtime.LaunchedEffect(Unit) {
                    if (!hasCamera) launcher.launch(Manifest.permission.CAMERA)
                }

                val vm: MainViewModel = viewModel()
                NavDrishtiScreen(viewModel = vm, hasCameraPermission = hasCamera)
            }
        }
    }
}
