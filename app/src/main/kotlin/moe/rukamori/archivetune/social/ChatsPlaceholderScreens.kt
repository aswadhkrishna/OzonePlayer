/*
 * Ozone Player (2026)
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.social

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.navigation.NavHostController

@Composable
internal fun ChatsPlaceholderScreen(
    @Suppress("UNUSED_PARAMETER") navController: NavHostController,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SocialDesignTokens.BackgroundOled)
            .padding(SocialDesignTokens.Space4),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "Chats",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            color = SocialDesignTokens.TextPrimary,
        )
        Text(
            text = "Social inbox & listening sessions coming next.",
            style = MaterialTheme.typography.bodyMedium,
            color = SocialDesignTokens.TextSecondary,
            modifier = Modifier.padding(top = SocialDesignTokens.Space2),
        )
    }
}

@Composable
internal fun ChatRoomPlaceholderScreen(
    @Suppress("UNUSED_PARAMETER") navController: NavHostController,
    threadId: String,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SocialDesignTokens.BackgroundOled)
            .padding(SocialDesignTokens.Space4),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "Chat Room",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            color = SocialDesignTokens.TextPrimary,
        )
        Text(
            text = threadId,
            style = MaterialTheme.typography.bodyMedium,
            color = SocialDesignTokens.TextSecondary,
            modifier = Modifier.padding(top = SocialDesignTokens.Space2),
        )
    }
}
