package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nadi2.client.core.AppInfo
import com.nadi2.client.core.Nadi2Config

/** Text shown on the home screen, kept apart from layout so it can be tested. */
data class HomeScreenText(val wordmark: String, val tagline: String, val serverLine: String) {
    companion object {
        fun from(config: Nadi2Config) = HomeScreenText(
            wordmark = AppInfo.NAME,
            tagline = AppInfo.TAGLINE,
            serverLine = "Server: ${config.baseUrl}",
        )
    }
}

/** First screen of every app: wordmark, tagline and the server in use. */
@Composable
fun HomeScreen(config: Nadi2Config = Nadi2Config(), modifier: Modifier = Modifier) {
    val text = HomeScreenText.from(config)
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = text.wordmark,
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 56.sp,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = text.tagline,
            color = MaterialTheme.colorScheme.onBackground,
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(32.dp))
        Text(
            text = text.serverLine,
            color = MaterialTheme.colorScheme.onBackground,
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
        )
    }
}

/** The whole app as one composable, so each platform shell stays a few lines long. */
@Composable
fun Nadi2App(config: Nadi2Config = Nadi2Config()) {
    Nadi2Theme {
        HomeScreen(config)
    }
}
