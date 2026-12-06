package com.dungeon.descent

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.dungeon.descent.core.GameContent

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val classes = GameContent.shared.classSkills.size
        setContent {
            MaterialTheme {
                Column(Modifier.padding(24.dp)) {
                    Text("Dungeon Descent", style = MaterialTheme.typography.headlineMedium,
                         modifier = Modifier.semantics { heading() })
                    Text("Native Android, coming soon. $classes classes loaded.")
                }
            }
        }
    }
}
