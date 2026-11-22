package com.example.system

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.MainActivity
import com.example.data.local.BlockingEngineCache
import com.example.ui.theme.FosteraEmerald
import com.example.ui.theme.FosteraIndigo
import com.example.ui.theme.FosteraTheme
import com.example.ui.theme.MidnightElevated
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.MidnightSurface

class BlockedInterventionActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val appName = intent.getStringExtra(EXTRA_APP_NAME) ?: "This app"
        val reasonTitle = intent.getStringExtra(EXTRA_REASON_TITLE) ?: "App Paused by Fostera"
        val reasonDetail = intent.getStringExtra(EXTRA_REASON_DETAIL) ?: "Focus rule active"

        setContent {
            FosteraTheme(darkTheme = true) {
                BlockedInterventionScreen(
                    appName = appName,
                    reasonTitle = reasonTitle,
                    reasonDetail = reasonDetail,
                    onGoHome = {
                        val home = Intent(Intent.ACTION_MAIN).apply {
                            addCategory(Intent.CATEGORY_HOME)
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK
                        }
                        startActivity(home)
                        finish()
                    },
                    onOpenFostera = {
                        val main = Intent(this, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                        }
                        startActivity(main)
                        finish()
                    },
                    onEmergencyPause = {
                        BlockingEngineCache.setEmergencyPause(applicationContext, 5)
                        finish()
                    }
                )
            }
        }
    }

    companion object {
        const val EXTRA_APP_NAME = "extra_app_name"
        const val EXTRA_PACKAGE_NAME = "extra_package_name"
        const val EXTRA_REASON_TITLE = "extra_reason_title"
        const val EXTRA_REASON_DETAIL = "extra_reason_detail"
        const val EXTRA_RULE_TYPE = "extra_rule_type"
    }
}

@Composable
private fun BlockedInterventionScreen(
    appName: String,
    reasonTitle: String,
    reasonDetail: String,
    onGoHome: () -> Unit,
    onOpenFostera: () -> Unit,
    onEmergencyPause: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(MidnightNavy, MidnightSurface, MidnightNavy)
                )
            )
            .safeDrawingPadding()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 480.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(92.dp)
                    .background(
                        Brush.radialGradient(
                            listOf(FosteraEmerald.copy(alpha = 0.35f), Color.Transparent)
                        ),
                        CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = CircleShape,
                    color = FosteraEmerald,
                    modifier = Modifier.size(64.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = "Fostera shield",
                            tint = Color.White,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }
            }

            Surface(
                color = FosteraIndigo.copy(alpha = 0.2f),
                shape = RoundedCornerShape(999.dp)
            ) {
                Text(
                    text = reasonTitle.uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color(0xFFBDB0FF),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }

            Text(
                text = "$appName is paused",
                style = MaterialTheme.typography.displayMedium,
                color = Color.White,
                textAlign = TextAlign.Center
            )

            Text(
                text = "$reasonDetail. Take a slow breath — protect your attention and keep your streak alive.",
                style = MaterialTheme.typography.bodyLarge,
                color = Color(0xFFC4CBE0),
                textAlign = TextAlign.Center
            )

            Surface(
                color = MidnightElevated,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PauseCircle,
                        contentDescription = null,
                        tint = FosteraEmerald,
                        modifier = Modifier.size(28.dp)
                    )
                    Column {
                        Text(
                            text = "Fostera Intervention",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White
                        )
                        Text(
                            text = "Real-time distraction shield recorded this save.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color(0xFFA8B1CC)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Button(
                onClick = onGoHome,
                colors = ButtonDefaults.buttonColors(
                    containerColor = FosteraEmerald,
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("intervention_home_button")
            ) {
                Icon(Icons.Rounded.Home, contentDescription = null)
                Spacer(Modifier.size(8.dp))
                Text("Return to Home", fontWeight = FontWeight.SemiBold)
            }

            OutlinedButton(
                onClick = onOpenFostera,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("intervention_open_fostera_button")
            ) {
                Text("Open Fostera Dashboard", color = Color.White)
            }

            TextButton(
                onClick = onEmergencyPause,
                modifier = Modifier.testTag("intervention_emergency_pause_button")
            ) {
                Text(
                    text = "Pause blocking for 5 minutes",
                    color = Color(0xFF9BA6C7)
                )
            }
        }
    }
}
