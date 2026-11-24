package com.example.spot.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import com.example.spot.R

/**
 * A spot photo from any https URL (Firebase Storage or elsewhere), loaded by Coil.
 * [placeholder] shows while loading, when the URL is missing, and when it fails (404, offline
 * with nothing cached): no shimmer, no fade, the photo simply replaces it once it is ready.
 * Coil keeps photos in a disk cache, so ones seen before also appear offline.
 */
@Composable
fun SpotImage(
    url: String?,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    contentScale: ContentScale = ContentScale.Crop,
    placeholder: @Composable BoxScope.() -> Unit = { SpotPhotoPlaceholder() },
) {
    var loaded by remember(url) { mutableStateOf(false) }
    Box(modifier) {
        if (!loaded) placeholder()
        if (url != null) {
            AsyncImage(
                model = url,
                contentDescription = contentDescription,
                contentScale = contentScale,
                onState = { loaded = it is AsyncImagePainter.State.Success },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** The fork-and-knife on blush used everywhere a photo is missing. */
@Composable
fun BoxScope.SpotPhotoPlaceholder(modifier: Modifier = Modifier, iconSize: Dp = 28.dp) {
    Box(
        modifier.matchParentSize().background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_restaurant),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
            modifier = Modifier.size(iconSize),
        )
    }
}
