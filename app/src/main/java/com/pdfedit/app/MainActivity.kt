package com.pdfedit.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.RectF
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PDFBoxResourceLoader.init(applicationContext)
        setContent { MaterialTheme { App() } }
    }
}

@Composable
fun App() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val work = remember { File(ctx.cacheDir, "work.pdf") }

    var loaded by remember { mutableStateOf(false) }
    var page by remember { mutableIntStateOf(0) }
    var count by remember { mutableIntStateOf(0) }
    var bmp by remember { mutableStateOf<Bitmap?>(null) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var p1 by remember { mutableStateOf<Offset?>(null) }
    var p2 by remember { mutableStateOf<Offset?>(null) }
    var showDialog by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    val undo = remember { mutableStateListOf<ByteArray>() }

    fun refresh(pg: Int) {
        scope.launch {
            try {
                val r = withContext(Dispatchers.IO) { PdfEngine.render(work, pg) }
                bmp = r.first; count = r.second; page = pg
                p1 = null; p2 = null
            } catch (e: Exception) {
                Toast.makeText(ctx, "Ýalňyşlyk: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    val openLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) scope.launch {
            withContext(Dispatchers.IO) {
                ctx.contentResolver.openInputStream(uri)!!.use { i ->
                    work.outputStream().use { o -> i.copyTo(o) }
                }
            }
            undo.clear(); loaded = true; refresh(0)
        }
    }

    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri != null) scope.launch {
            withContext(Dispatchers.IO) {
                ctx.contentResolver.openOutputStream(uri)!!.use { o ->
                    work.inputStream().use { i -> i.copyTo(o) }
                }
            }
            Toast.makeText(ctx, "Saklandy", Toast.LENGTH_SHORT).show()
        }
    }

    val txtLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) scope.launch {
            try {
                val t = withContext(Dispatchers.IO) { PdfEngine.extractText(work) }
                withContext(Dispatchers.IO) {
                    ctx.contentResolver.openOutputStream(uri)!!.use { it.write(t.toByteArray(Charsets.UTF_8)) }
                }
                Toast.makeText(ctx, "TXT saklandy", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(ctx, "Ýalňyşlyk: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    Column(Modifier.fillMaxSize().systemBarsPadding().padding(8.dp)) {
        Row {
            Button(onClick = { openLauncher.launch(arrayOf("application/pdf")) }) { Text("Aç") }
            Button(
                modifier = Modifier.padding(start = 6.dp),
                enabled = undo.isNotEmpty(),
                onClick = {
                    work.writeBytes(undo.removeAt(undo.lastIndex))
                    refresh(page)
                }
            ) { Text("Yza") }
            Button(
                modifier = Modifier.padding(start = 6.dp),
                enabled = loaded,
                onClick = { saveLauncher.launch("edited.pdf") }
            ) { Text("Sakla") }
        }
        if (loaded) {
            Row(Modifier.padding(top = 4.dp)) {
                Button(onClick = {
                    scope.launch {
                        try {
                            val t = withContext(Dispatchers.IO) { PdfEngine.extractText(work) }
                            if (t.isBlank()) {
                                Toast.makeText(ctx, "Tekst tapylmady (skan edilen PDF bolmagy mümkin)", Toast.LENGTH_LONG).show()
                            } else {
                                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("pdf", t))
                                Toast.makeText(ctx, "Tekst nusgalandy", Toast.LENGTH_SHORT).show()
                            }
                        } catch (e: Exception) {
                            Toast.makeText(ctx, "Ýalňyşlyk: ${e.message}", Toast.LENGTH_LONG).show()
                        }
                    }
                }) { Text("Tekst nusgala") }
                Button(
                    modifier = Modifier.padding(start = 6.dp),
                    onClick = { txtLauncher.launch("text.txt") }
                ) { Text("TXT ýükle") }
            }
            Row(Modifier.padding(vertical = 4.dp)) {
                TextButton(enabled = page > 0, onClick = { refresh(page - 1) }) { Text("◀") }
                Text("${page + 1} / $count", Modifier.padding(top = 12.dp))
                TextButton(enabled = page < count - 1, onClick = { refresh(page + 1) }) { Text("▶") }
                TextButton(
                    enabled = count > 1,
                    onClick = {
                        scope.launch {
                            try {
                                undo.add(work.readBytes())
                                withContext(Dispatchers.IO) { PdfEngine.deletePage(work, page) }
                                refresh(minOf(page, count - 2))
                            } catch (e: Exception) {
                                undo.removeAt(undo.lastIndex)
                                Toast.makeText(ctx, "Ýalňyşlyk: ${e.message}", Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                ) { Text("Sahypany poz") }
            }
            Text("Tekstiň üstünde barmagyňy süýşür, gönüburçluk saýla.")
        } else {
            Text("PDF aç diýip başla.", Modifier.padding(top = 12.dp))
        }

        bmp?.let { b ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(b.width.toFloat() / b.height)
                    .onSizeChanged { boxSize = it }
                    .pointerInput(page, b) {
                        detectDragGestures(
                            onDragStart = { p1 = it; p2 = it },
                            onDrag = { change, _ -> p2 = change.position },
                            onDragEnd = { if (p1 != null && p2 != null) { text = ""; showDialog = true } }
                        )
                    }
            ) {
                Image(
                    bitmap = b.asImageBitmap(), contentDescription = null,
                    modifier = Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds
                )
                Canvas(Modifier.fillMaxSize()) {
                    val a = p1; val c = p2
                    if (a != null && c != null) {
                        drawRect(
                            Color.Red.copy(alpha = 0.3f),
                            topLeft = Offset(minOf(a.x, c.x), minOf(a.y, c.y)),
                            size = Size(kotlin.math.abs(a.x - c.x), kotlin.math.abs(a.y - c.y))
                        )
                    }
                }
            }
        }
    }

    if (showDialog) {
        AlertDialog(
            onDismissRequest = { showDialog = false; p1 = null; p2 = null },
            title = { Text("Täze tekst") },
            text = {
                OutlinedTextField(
                    value = text, onValueChange = { text = it },
                    label = { Text("Boş goýsaň, tekst diňe öçýär") }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val b = bmp; val a = p1; val c = p2
                    showDialog = false
                    if (b != null && a != null && c != null && boxSize.width > 0) {
                        val k = b.width.toFloat() / boxSize.width / PdfEngine.SCALE
                        val rect = RectF(
                            minOf(a.x, c.x) * k, minOf(a.y, c.y) * k,
                            maxOf(a.x, c.x) * k, maxOf(a.y, c.y) * k
                        )
                        scope.launch {
                            try {
                                undo.add(work.readBytes())
                                withContext(Dispatchers.IO) {
                                    PdfEngine.applyEdit(ctx, work, page, rect, text)
                                }
                                refresh(page)
                            } catch (e: Exception) {
                                undo.removeAt(undo.lastIndex)
                                Toast.makeText(ctx, "Ýalňyşlyk: ${e.message}", Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                }) { Text("Ulan") }
            },
            dismissButton = {
                TextButton(onClick = { showDialog = false; p1 = null; p2 = null }) { Text("Ýatyr") }
            }
        )
    }
}
