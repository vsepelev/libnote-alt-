package com.college.libnote.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.college.libnote.LibnoteViewModel

@Composable
fun AboutScreen(viewModel: LibnoteViewModel) {
    val context = LocalContext.current
    val isDarkTheme by viewModel.isDarkTheme.collectAsState()
    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(16.dp))
        Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, modifier = Modifier.size(64.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(8.dp))
        Text("Libnote", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text("Литература всегда под рукой", style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(20.dp))
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Тёмная тема оформления", fontWeight = FontWeight.Medium)
                Switch(checked = isDarkTheme, onCheckedChange = { viewModel.toggleTheme() })
            }
        }
        Spacer(Modifier.height(12.dp))
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Навигатор литературы для колледжа", fontWeight = FontWeight.SemiBold)
                Text("Источник данных: Google Books API (v1)", style = MaterialTheme.typography.bodySmall)
                OutlinedButton(
                    onClick = {
                        val docsHost = listOf("developers", "google", "com").joinToString(".")
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://$docsHost/books/docs/v1/using"))
                        context.startActivity(intent)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Открыть документацию API")
                }
                Text(
                    "Актуальность кэша: 7 дней (168 часов). Сохранённые книги, статусы чтения и заметки доступны офлайн.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}
