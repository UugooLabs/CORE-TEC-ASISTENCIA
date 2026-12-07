package com.example.ui.components

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import java.util.Locale

@Composable
fun UserAvatar(
  photoUrl: String,
  displayName: String,
  email: String,
  modifier: Modifier = Modifier,
  size: Dp = 44.dp,
) {
  val sourceText = displayName.ifBlank { email.substringBefore("@") }.trim()
  val initials = sourceText
    .split(" ", ".", "_")
    .filter { it.isNotBlank() }
    .take(2)
    .joinToString("") { it.first().uppercaseChar().toString() }
    .ifBlank { "?" }
    .uppercase(Locale.ROOT)

  val decodedDataBitmap = remember(photoUrl) {
    if (!photoUrl.startsWith("data:image", ignoreCase = true)) {
      null
    } else {
      val base64Part = photoUrl.substringAfter("base64,", "")
      if (base64Part.isBlank()) {
        null
      } else {
        runCatching {
          val bytes = Base64.decode(base64Part, Base64.DEFAULT)
          BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }.getOrNull()
      }
    }
  }

  Surface(
    modifier = modifier.size(size),
    shape = CircleShape,
    color = MaterialTheme.colorScheme.primaryContainer,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    when {
      decodedDataBitmap != null -> {
        Image(
          bitmap = decodedDataBitmap,
          contentDescription = "Foto de perfil de ${displayName.ifBlank { email }}",
          contentScale = ContentScale.Crop,
          modifier = Modifier
            .fillMaxSize()
            .clip(CircleShape),
        )
      }
      photoUrl.isNotBlank() && !photoUrl.startsWith("data:", ignoreCase = true) -> {
        SubcomposeAsyncImage(
          model = photoUrl,
          contentDescription = "Foto de perfil de ${displayName.ifBlank { email }}",
          contentScale = ContentScale.Crop,
          modifier = Modifier
            .fillMaxSize()
            .clip(CircleShape),
          loading = {
            AvatarInitialsFallback(initials = initials, size = size)
          },
          error = {
            AvatarInitialsFallback(initials = initials, size = size)
          },
        )
      }
      else -> {
        AvatarInitialsFallback(initials = initials, size = size)
      }
    }
  }
}

@Composable
private fun AvatarInitialsFallback(
  initials: String,
  size: Dp,
) {
  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(MaterialTheme.colorScheme.primaryContainer),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = initials,
      style = MaterialTheme.typography.titleMedium.copy(
        fontSize = (size.value * 0.36f).sp,
        fontWeight = FontWeight.Bold,
      ),
      color = MaterialTheme.colorScheme.onPrimaryContainer,
    )
  }
}
