/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.ui.theme.ArchiveTuneTheme
import moe.rukamori.archivetune.viewmodels.LoginEvent
import moe.rukamori.archivetune.viewmodels.LoginViewModel

@AndroidEntryPoint
class LoginActivity : ComponentActivity() {
    companion object {
        const val EXTRA_START_URL = "start_url"

        fun createIntent(
            context: Context,
            startUrl: String? = null,
        ): Intent =
            Intent(context, LoginActivity::class.java).apply {
                startUrl?.trim()?.takeIf { it.isNotEmpty() }?.let {
                    putExtra(EXTRA_START_URL, it)
                }
            }

        fun launch(
            context: Context,
            startUrl: String? = null,
        ) {
            context.startActivity(createIntent(context, startUrl))
        }
    }

    private val viewModel: LoginViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.layoutDirection = View.LAYOUT_DIRECTION_LTR
        WindowCompat.setDecorFitsSystemWindows(window, false)

        val startUrl = intent?.getStringExtra(EXTRA_START_URL)

        setContent {
            ArchiveTuneTheme {
                val screenState by viewModel.screenState.collectAsStateWithLifecycle()
                val loginSuccessMessage = stringResource(R.string.login_success)

                LaunchedEffect(viewModel, loginSuccessMessage) {
                    viewModel.events.collect { event ->
                        when (event) {
                            LoginEvent.Completed -> {
                                Toast.makeText(this@LoginActivity, loginSuccessMessage, Toast.LENGTH_SHORT).show()
                                finish()
                            }
                        }
                    }
                }

                LoginWebViewContent(
                    startUrl = startUrl,
                    screenState = screenState,
                    onVisitorDataExtracted = viewModel::onVisitorDataExtracted,
                    onDataSyncIdExtracted = viewModel::onDataSyncIdExtracted,
                    onPoTokenExtracted = viewModel::onPoTokenExtracted,
                    onCookiesCaptured = viewModel::onCookiesCaptured,
                    onRetryLogin = viewModel::retryLogin,
                    onClose = ::finish,
                )
            }
        }
    }
}
