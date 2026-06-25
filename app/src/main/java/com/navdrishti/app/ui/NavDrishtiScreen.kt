package com.navdrishti.app.ui

import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.navdrishti.app.MainViewModel
import com.navdrishti.app.core.ScanState

/**
 * Voice-first, single-action screen:
 *  - The entire center is one huge "Scan" target (easy to hit without looking).
 *  - Status changes are exposed as a TalkBack live region.
 *  - A language chip cycles English → Hindi → Kannada.
 *  - Bundled demo buttons provide a stage-safe fallback if the live camera fails.
 */
@Composable
fun NavDrishtiScreen(
    viewModel: MainViewModel,
    hasCameraPermission: Boolean
) {
    val state by viewModel.state.collectAsState()
    val language by viewModel.language.collectAsState()
    val guiding by viewModel.guiding.collectAsState()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // The PreviewView lets a sighted helper aim; the app works without looking at it.
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    // Guidance can be toggled whenever the model is up (not while warming/erroring).
    val controlEnabled = hasCameraPermission &&
        state !is ScanState.Warming &&
        state !is ScanState.ModelError

    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {

        if (hasCameraPermission) {
            AndroidView(
                factory = { previewView },
                modifier = Modifier.fillMaxSize()
            )
            // Attach CameraX once we have a lifecycle + preview surface.
            androidx.compose.runtime.LaunchedEffect(Unit) {
                viewModel.attachCamera(lifecycleOwner, previewView)
            }
        }

        // Dim overlay so high-contrast text stays readable over the camera feed.
        Box(modifier = Modifier.fillMaxSize().background(Color(0x99000000)))

        Column(
            modifier = Modifier.fillMaxSize().padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // ---- Top bar: title + language toggle ----
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "NavDrishti",
                    color = MaterialTheme.colorScheme.onBackground,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold
                )
                OutlinedButton(onClick = { viewModel.toggleLanguage() }) {
                    Text(
                        text = language.displayName,
                        modifier = Modifier.semantics {
                            contentDescription = "Output language: ${language.displayName}. Tap to change."
                        }
                    )
                }
            }

            // ---- Giant guidance toggle ----
            Button(
                onClick = { viewModel.toggleGuidance() },
                enabled = controlEnabled,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .semantics {
                        contentDescription = if (guiding) {
                            "Stop guidance. Double tap to stop continuous guidance."
                        } else {
                            "Start guidance. Double tap to start continuous hands-free guidance."
                        }
                    }
            ) {
                Text(
                    text = if (guiding) "STOP" else "START\nGUIDANCE",
                    fontSize = 40.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
            }

            // ---- Status / result (TalkBack live region) ----
            StatusPanel(state = state, cameraPermission = hasCameraPermission)

            // ---- Stage-safe demo fallback ----
            DemoRow(onPick = { viewModel.scanDemoAsset(it) })
        }
    }
}

@Composable
private fun StatusPanel(state: ScanState, cameraPermission: Boolean) {
    val message = when {
        !cameraPermission -> "Camera permission is required. Please grant it in settings."
        state is ScanState.Warming -> state.message
        state is ScanState.ModelError -> state.message
        state is ScanState.Ready -> "Ready. Tap START GUIDANCE to begin."
        state is ScanState.Working -> state.stage
        state is ScanState.Result -> state.sentence
        state is ScanState.ScanError -> state.message
        else -> ""
    }
    val isAlert = state is ScanState.ModelError || state is ScanState.ScanError

    Text(
        text = message,
        color = if (isAlert) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onBackground,
        fontSize = 24.sp,
        fontWeight = FontWeight.Medium,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 16.dp)
            .semantics {
                liveRegion = LiveRegionMode.Assertive
                contentDescription = message
            }
    )
}

@Composable
private fun DemoRow(onPick: (String) -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = "Demo fallback",
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 14.sp
        )
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            DemoButton("1", "demo/scenario1.jpg", onPick)
            DemoButton("2", "demo/scenario2.jpg", onPick)
            DemoButton("3", "demo/scenario3.jpg", onPick)
        }
    }
}

@Composable
private fun DemoButton(label: String, asset: String, onPick: (String) -> Unit) {
    OutlinedButton(
        onClick = { onPick(asset) },
        modifier = Modifier.semantics {
            contentDescription = "Demo scenario $label"
        }
    ) {
        Text("Demo $label")
    }
}
