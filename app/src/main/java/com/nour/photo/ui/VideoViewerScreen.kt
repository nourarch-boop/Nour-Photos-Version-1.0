package com.nour.photo.ui

import android.net.Uri
import android.widget.MediaController
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

@Composable
fun VideoViewerScreen(uri: Uri, title: String, lifecycle: Lifecycle, onBack: () -> Unit, onShare: () -> Unit) {
    val context = LocalContext.current
    var playbackFailed by remember(uri) { mutableStateOf(false) }
    val player = remember(uri) {
        VideoView(context).apply {
            setMediaController(MediaController(context))
        }
    }

    BackHandler(onBack = onBack)

    DisposableEffect(player, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) player.pause()
        }
        lifecycle.addObserver(observer)
        player.setOnErrorListener { _, _, _ ->
            playbackFailed = true
            true
        }
        player.setVideoURI(uri)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) player.start()
        onDispose {
            lifecycle.removeObserver(observer)
            player.setOnErrorListener(null)
            player.setMediaController(null)
            player.stopPlayback()
        }
    }

    Column(Modifier.fillMaxSize().background(Color(0xFF141618)).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            Text(title, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            IconButton(onClick = onShare) {
                Icon(Icons.Rounded.Share, contentDescription = "Share video", tint = Color.White)
            }
        }
        Box(Modifier.fillMaxWidth().weight(1f).background(Color.Black), contentAlignment = Alignment.Center) {
            if (playbackFailed) {
                Text("Couldn't play this video", color = Color.White)
            } else {
                AndroidView(factory = { player }, modifier = Modifier.fillMaxSize())
            }
        }
    }
}
