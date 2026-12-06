package com.shabab.rubidium

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.shabab.rubidium.RubidiumApp
import com.shabab.rubidium.data.service.MonitorNotification

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            // W9.2: a notification tap can deep-link into Battery
            // statistics (the monitor notification's content intent).
            RubidiumApp(
                initialRoute = intent.getStringExtra(MonitorNotification.EXTRA_OPEN_ROUTE)
            )
        }
    }
}
