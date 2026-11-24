package com.example.spot.ui.connectivity

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.example.spot.ui.theme.SpotTheme

@Composable
private fun Frame(state: ConnectivityUiState) = SpotTheme {
    Box(Modifier.background(MaterialTheme.colorScheme.background)) {
        ConnectivityFrame(state, onRetry = {}, replaceWhenEmpty = true) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Screen content") }
        }
    }
}

@Preview(name = "1 Banner: offline", widthDp = 360, heightDp = 240)
@Composable
private fun BannerOfflinePreview() = Frame(ConnectivityUiState(banner = BannerMessage.Offline))

@Preview(name = "2 Banner: can't refresh, font 200%", widthDp = 360, heightDp = 240, fontScale = 2f)
@Composable
private fun BannerFailedPreview() = Frame(ConnectivityUiState(banner = BannerMessage.CantRefresh))

@Preview(name = "3 Banner: offline, 320 wide, font 200%", widthDp = 320, heightDp = 240, fontScale = 2f)
@Composable
private fun BannerNarrowPreview() = Frame(ConnectivityUiState(banner = BannerMessage.Offline))

@Preview(name = "4 Cold start offline, no cache", widthDp = 360, heightDp = 640)
@Composable
private fun OfflineEmptyPreview() = Frame(ConnectivityUiState(blocking = BlockingReason.Offline))

@Preview(name = "5 Can't reach the server", widthDp = 360, heightDp = 640)
@Composable
private fun CantReachPreview() = Frame(ConnectivityUiState(blocking = BlockingReason.CantReach))

@Preview(name = "6 Permission denied (rules)", widthDp = 360, heightDp = 640)
@Composable
private fun NoAccessPreview() = Frame(ConnectivityUiState(blocking = BlockingReason.NoAccess))

@Preview(name = "7 Empty collection, font 200%", widthDp = 360, heightDp = 640, fontScale = 2f)
@Composable
private fun EmptyCollectionPreview() = Frame(ConnectivityUiState(blocking = BlockingReason.NoSpotsYet))

@Preview(name = "8 Timed out, small screen landscape", widthDp = 568, heightDp = 320)
@Composable
private fun TimedOutLandscapePreview() = Frame(ConnectivityUiState(blocking = BlockingReason.TimedOut))
