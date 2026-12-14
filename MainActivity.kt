package com.libris.reader

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.os.Bundle
import android.os.ParcelFileDescriptor
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class Book(val name: String, val path: String, val type: String)

class MainActivity : ComponentActivity() {
    private val books = mutableStateListOf<Book>()
    private var selected by mutableStateOf<Book?>(null)
    private var textContent by mutableStateOf("")
    private var pdfBitmap by mutableStateOf<Bitmap?>(null)
    private var pdfPage by mutableIntStateOf(0)
    private var pdfPages by mutableIntStateOf(0)
    private var fontSize by mutableFloatStateOf(19f)
    private var theme by mutableStateOf("Claro")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loadBooks()
        setContent { LibrisApp() }
    }

    private fun loadBooks() {
        val dir = File(filesDir, "books")
        dir.mkdirs()
        dir.listFiles()?.forEach { f ->
            val type = if (f.extension.lowercase() == "pdf") "PDF" else "TXT"
            if (type == "PDF" || type == "TXT") books.add(Book(f.nameWithoutExtension, f.absolutePath, type))
        }
    }

    private fun importBook(uri: android.net.Uri) {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val name = (contentResolver.query(uri, null, null, null, null)?.use { c ->
                    val i = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (c.moveToFirst() && i >= 0) c.getString(i) else null
                } ?: "Livro").replace(Regex("[^A-Za-z0-9À-ÿ._ -]"), "_")
                val ext = name.substringAfterLast('.', "").lowercase()
                if (ext !in listOf("pdf", "txt")) return@launch
                val dest = File(File(filesDir, "books"), name)
                contentResolver.openInputStream(uri)?.use { input -> dest.outputStream().use { input.copyTo(it) } }
                withContext(Dispatchers.Main) {
                    if (books.none { it.path == dest.absolutePath }) {
                        books.add(Book(name.substringBeforeLast('.', name), dest.absolutePath, ext.uppercase()))
                    }
                }
            } catch (_: Exception) { }
        }
    }

    private fun openBook(book: Book) {
        selected = book
        pdfBitmap = null
        if (book.type == "TXT") {
            textContent = runCatching { File(book.path).readText(Charsets.UTF_8) }.getOrDefault("Não foi possível abrir este arquivo.")
        } else {
            pdfPage = 0
            renderPdf(book, 0)
        }
    }

    private fun renderPdf(book: Book, page: Int) {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val fd = ParcelFileDescriptor.open(File(book.path), ParcelFileDescriptor.MODE_READ_ONLY)
                val renderer = PdfRenderer(fd)
                val count = renderer.pageCount
                val safePage = page.coerceIn(0, count - 1)
                val p = renderer.openPage(safePage)
                val bmp = Bitmap.createBitmap((p.width * 1.5f).toInt(), (p.height * 1.5f).toInt(), Bitmap.Config.ARGB_8888)
                bmp.eraseColor(AndroidColor.WHITE)
                p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                p.close()
                renderer.close()
                fd.close()
                withContext(Dispatchers.Main) {
                    pdfPages = count
                    pdfPage = safePage
                    pdfBitmap = bmp
                }
            } catch (_: Exception) { }
        }
    }

    @Composable
    private fun LibrisApp() {
        val bg = when (theme) {
            "Escuro" -> Color(0xFF171717)
            "Sépia" -> Color(0xFFF1E4C8)
            else -> Color(0xFFF7F5F0)
        }
        val fg = if (theme == "Escuro") Color(0xFFF4F0E8) else Color(0xFF25231F)
        MaterialTheme(colorScheme = lightColorScheme(primary = Color(0xFF765548), background = bg)) {
            Surface(Modifier.fillMaxSize(), color = bg) {
                val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                    if (uri != null) importBook(uri)
                }
                if (selected == null) {
                    Column(Modifier.fillMaxSize().padding(22.dp)) {
                        Text("LIBRIS", color = Color(0xFF765548), fontSize = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 4.sp)
                        Spacer(Modifier.height(8.dp))
                        Text("Sua biblioteca.", color = fg, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                        Text("Um lugar tranquilo para ler.", color = fg.copy(alpha = .65f), fontSize = 15.sp)
                        Spacer(Modifier.height(24.dp))
                        Button(onClick = { picker.launch(arrayOf("application/pdf", "text/plain")) },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF765548)),
                            modifier = Modifier.fillMaxWidth().height(52.dp)) {
                            Text("＋  Importar livro (PDF ou TXT)", fontSize = 15.sp)
                        }
                        Spacer(Modifier.height(24.dp))
                        Text("MINHA ESTANTE  ·  ${books.size} LIVROS", color = fg.copy(alpha = .6f), fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                        Spacer(Modifier.height(12.dp))
                        if (books.isEmpty()) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("▤", fontSize = 54.sp, color = Color(0xFFB7A99A))
                                    Spacer(Modifier.height(12.dp))
                                    Text("Sua estante está vazia", color = fg, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                                    Text("Importe seu primeiro PDF ou TXT.", color = fg.copy(alpha = .6f), fontSize = 14.sp)
                                }
                            }
                        } else {
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(books) { book ->
                                    Row(
                                        Modifier.fillMaxWidth().background(if (theme == "Escuro") Color(0xFF262626) else Color.White, RoundedCornerShape(14.dp))
                                            .clickable { openBook(book) }.padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(Modifier.size(54.dp, 70.dp).background(Color(0xFF765548), RoundedCornerShape(7.dp)), contentAlignment = Alignment.Center) {
                                            Text(if (book.type == "PDF") "PDF" else "TXT", color = Color.White, fontWeight = FontWeight.Bold)
                                        }
                                        Spacer(Modifier.width(14.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(book.name, color = fg, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                                            Text("${book.type}  ·  Toque para ler", color = fg.copy(alpha = .55f), fontSize = 13.sp)
                                        }
                                        Text("›", color = fg.copy(alpha = .5f), fontSize = 28.sp)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("‹  Biblioteca", color = Color(0xFF9B725F), modifier = Modifier.clickable { selected = null }, fontSize = 16.sp)
                            Spacer(Modifier.weight(1f))
                            Text(selected!!.type, color = fg.copy(alpha = .5f), fontSize = 12.sp)
                        }
                        Spacer(Modifier.height(18.dp))
                        Text(selected!!.name, color = fg, fontWeight = FontWeight.Bold, fontSize = 21.sp)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Aparência:", color = fg.copy(alpha = .6f), fontSize = 12.sp)
                            Spacer(Modifier.width(8.dp))
                            listOf("Claro", "Sépia", "Escuro").forEach { t ->
                                Text(t, modifier = Modifier.padding(end = 12.dp).clickable { theme = t },
                                    color = if (theme == t) Color(0xFF9B725F) else fg.copy(alpha = .55f), fontSize = 12.sp,
                                    fontWeight = if (theme == t) FontWeight.Bold else FontWeight.Normal)
                            }
                        }
                        if (selected!!.type == "TXT") {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("A−", color = fg, modifier = Modifier.clickable { fontSize = (fontSize - 1).coerceAtLeast(13f) }.padding(8.dp))
                                Text("Tamanho", color = fg.copy(alpha = .6f), fontSize = 12.sp)
                                Text("A+", color = fg, modifier = Modifier.clickable { fontSize = (fontSize + 1).coerceAtMost(30f) }.padding(8.dp))
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        if (selected!!.type == "TXT") {
                            LazyColumn(Modifier.fillMaxSize().background(bg)) {
                                item {
                                    Text(textContent, color = fg, fontSize = fontSize.sp, lineHeight = (fontSize * 1.65f).sp)
                                }
                            }
                        } else {
                            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                                pdfBitmap?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxWidth().fillMaxHeight()) }
                                    ?: CircularProgressIndicator(color = Color(0xFF9B725F))
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = { renderPdf(selected!!, pdfPage - 1) }, enabled = pdfPage > 0) { Text("Anterior") }
                                Text("${if (pdfPages == 0) 0 else pdfPage + 1} / $pdfPages", color = fg)
                                TextButton(onClick = { renderPdf(selected!!, pdfPage + 1) }, enabled = pdfPage < pdfPages - 1) { Text("Próxima") }
                            }
                        }
                    }
                }
            }
        }
    }
}
