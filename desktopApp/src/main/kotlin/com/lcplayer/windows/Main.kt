package com.lcplayer.windows

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.window.application

fun main() = application {
  Window(
    onCloseRequest = ::exitApplication,
    title = "LC Player",
    state = WindowState(size = DpSize(1280.dp, 720.dp))
  ) {
    MaterialTheme {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .background(Color(0xFF121212)),
        contentAlignment = Alignment.Center
      ) {
        Text(
          text = "LC Player",
          color = Color.White,
          style = MaterialTheme.typography.headlineMedium
        )
      }
    }
  }
}
