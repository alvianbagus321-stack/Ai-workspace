package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.example.ui.NexaAppRoot
import com.example.ui.NexaViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: NexaViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleOAuthIntentIfPresent(intent)
        setContent {
            NexaAppRoot(viewModel = viewModel)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleOAuthIntentIfPresent(intent)
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshPermissionSnapshot()
    }

    private fun handleOAuthIntentIfPresent(incomingIntent: Intent?) {
        val data = incomingIntent?.data ?: return
        if (data.scheme.equals("nexa", ignoreCase = true) &&
            data.host.equals("oauth", ignoreCase = true)
        ) {
            viewModel.handleOAuthCallbackUri(data)
        }
    }
}
