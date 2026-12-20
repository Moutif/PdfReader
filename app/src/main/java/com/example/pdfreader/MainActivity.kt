package com.example.pdfreader

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** غلاف بسيط حول PdfRenderer (يسمح بفتح صفحة واحدة فقط في كل مرة) */
class PdfDoc(private val pfd: ParcelFileDescriptor) {
    private val renderer = PdfRenderer(pfd)
    val pageCount: Int get() = renderer.pageCount

    fun render(index: Int, width: Int): Bitmap = synchronized(this) {
        renderer.openPage(index).use { page ->
            val height = (width.toFloat() * page.height / page.width).toInt().coerceAtLeast(1)
            val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            bmp.eraseColor(Color.WHITE)
            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            bmp
        }
    }

    fun close() {
        renderer.close()
        pfd.close()
    }
}

class MainActivity : ComponentActivity() {

    private var doc by mutableStateOf<PdfDoc?>(null)
    private var fileName by mutableStateOf("قارئ PDF")

    private fun openPdf(uri: Uri) {
        try {
            val pfd = contentResolver.openFileDescriptor(uri, "r") ?: return
            val newDoc = PdfDoc(pfd)
            doc?.close()
            doc = newDoc
            fileName = uri.lastPathSegment?.substringAfterLast('/') ?: "PDF"
        } catch (e: SecurityException) {
            Toast.makeText(this, "الملف محمي بكلمة مرور", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(this, "تعذر فتح الملف", Toast.LENGTH_LONG).show()
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // فتح الملف عند اختياره من مدير الملفات أو واتساب...
        if (intent?.action == Intent.ACTION_VIEW) intent.data?.let { openPdf(it) }

        setContent {
            MaterialTheme {
                var zoom by remember { mutableStateOf(1f) }
                val listState = rememberLazyListState()
                val picker = rememberLauncherForActivityResult(
                    ActivityResultContracts.OpenDocument()
                ) { uri -> uri?.let { openPdf(it) } }

                val current = doc
                val title = if (current != null)
                    "${listState.firstVisibleItemIndex + 1} / ${current.pageCount}"
                else "قارئ PDF"

                Scaffold(
                    topBar = {
                        TopAppBar(
                            title = { Text(title) },
                            actions = {
                                if (current != null) {
                                    TextButton(onClick = { zoom = (zoom - 0.25f).coerceAtLeast(1f) }) { Text("−") }
                                    TextButton(onClick = { zoom = (zoom + 0.25f).coerceAtMost(3f) }) { Text("+") }
                                }
                                TextButton(onClick = { picker.launch(arrayOf("application/pdf")) }) { Text("فتح") }
                            }
                        )
                    }
                ) { padding ->
                    Box(
                        Modifier
                            .padding(padding)
                            .fillMaxSize()
                            .background(androidx.compose.ui.graphics.Color(0xFF3A3A3A)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (current == null) {
                            Button(onClick = { picker.launch(arrayOf("application/pdf")) }) {
                                Text("اختر ملف PDF")
                            }
                        } else {
                            val screenW = LocalConfiguration.current.screenWidthDp.dp
                            val pageW = screenW * zoom
                            Box(Modifier.fillMaxSize().horizontalScroll(rememberScrollState())) {
                                LazyColumn(
                                    state = listState,
                                    modifier = Modifier.width(pageW),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    items(count = current.pageCount, key = { it }) { index ->
                                        PdfPage(current, index, pageW)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        doc?.close()
        super.onDestroy()
    }
}

@Composable
fun PdfPage(doc: PdfDoc, index: Int, pageWidth: androidx.compose.ui.unit.Dp) {
    val widthPx = with(LocalDensity.current) { pageWidth.roundToPx() }
    val bitmap by produceState<Bitmap?>(null, doc, index, widthPx) {
        value = withContext(Dispatchers.IO) { doc.render(index, widthPx) }
    }
    val bmp = bitmap
    if (bmp != null) {
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = "صفحة ${index + 1}",
            modifier = Modifier.fillMaxWidth(),
            contentScale = ContentScale.FillWidth
        )
    } else {
        Box(Modifier.fillMaxWidth().height(400.dp).background(androidx.compose.ui.graphics.Color.White))
    }
}
