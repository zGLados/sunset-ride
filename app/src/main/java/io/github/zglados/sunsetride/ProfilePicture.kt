package io.github.zglados.sunsetride

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Rect
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.math.ceil

/** The user's own picture: a small copy inside the app, only copied into the user's own backup file. The original is not touched. */
object ProfilePicture {
    private const val SIZE = 384

    private fun file(context: Context) = File(context.filesDir, "profile.jpg")

    suspend fun load(context: Context): Bitmap? = withContext(Dispatchers.IO) {
        file(context).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }
    }

    /** Saves the square in the middle of the picture. The copy has no metadata such as the place. */
    suspend fun save(context: Context, uri: Uri): Bitmap = withContext(Dispatchers.IO) {
        val square = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val scale = SIZE.toDouble() / minOf(info.size.width, info.size.height)
            val width = ceil(info.size.width * scale).toInt().coerceAtLeast(SIZE)
            val height = ceil(info.size.height * scale).toInt().coerceAtLeast(SIZE)
            decoder.setTargetSize(width, height)
            val left = (width - SIZE) / 2
            val top = (height - SIZE) / 2
            decoder.crop = Rect(left, top, left + SIZE, top + SIZE)
        }
        // First next to it, so a full memory does not destroy the old picture
        val new = File(context.filesDir, "profile.new")
        val written = new.outputStream().use { square.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        if (!written || !new.renameTo(file(context))) throw IOException("The picture could not be saved")
        square
    }

    suspend fun bytes(context: Context): ByteArray? = withContext(Dispatchers.IO) { file(context).takeIf { it.exists() }?.readBytes() }

    /** From a backup. A picture chosen on this phone stays, something that is no picture is ignored. */
    suspend fun restore(context: Context, picture: ByteArray): Unit = withContext(Dispatchers.IO) {
        val known = file(context).exists() || BitmapFactory.decodeByteArray(picture, 0, picture.size) == null
        if (!known) file(context).writeBytes(picture)
    }

    suspend fun remove(context: Context): Unit = withContext(Dispatchers.IO) { file(context).delete() }
}

/** The picture in the header. A tap chooses one, or offers to change it. */
@Composable
fun Avatar() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var picture by remember { mutableStateOf<Bitmap?>(null) }
    var asking by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { picture = ProfilePicture.load(context) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            try {
                picture = ProfilePicture.save(context, uri)
            } catch (_: IOException) {
                Toast.makeText(context, "This picture cannot be used.", Toast.LENGTH_LONG).show()
            }
        }
    }
    val choose = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    Box(
        Modifier.size(48.dp).clip(CircleShape).background(Color(0xFFD9D2D8))
            .clickable(onClickLabel = "Change profile picture", role = Role.Button) { if (picture == null) choose() else asking = true },
    ) {
        val own = picture
        if (own != null) {
            Image(remember(own) { own.asImageBitmap() }, "Profile picture", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Drawn()
        }
    }
    if (asking) {
        AlertDialog(
            onDismissRequest = { asking = false },
            containerColor = Panel, titleContentColor = Ink, textContentColor = Soft,
            title = { Text("Profile picture") },
            text = { Text("It stays on this phone.") },
            confirmButton = { TextButton({ asking = false; choose() }) { Text("Choose another", color = Mint) } },
            dismissButton = {
                TextButton({
                    asking = false
                    scope.launch {
                        ProfilePicture.remove(context)
                        picture = null
                    }
                }) { Text("Remove", color = Ink) }
            },
        )
    }
}

/** A rider with a helmet, as long as there is no own picture. */
@Composable
private fun Drawn() = Canvas(Modifier.fillMaxSize()) {
    val u = size.width / 46
    drawOval(Color(0xFF57405F), Offset(5 * u, 32 * u), Size(36 * u, 28 * u))
    drawCircle(Color(0xFFC98F6D), 10 * u, Offset(23 * u, 24 * u))
    drawArc(Mint, 180f, 180f, true, Offset(11 * u, 8 * u), Size(25 * u, 26 * u))
    drawLine(Color(0xFF2C6B55), Offset(19 * u, 10 * u), Offset(17.5f * u, 20 * u), 2 * u)
    drawLine(Color(0xFF2C6B55), Offset(27 * u, 10 * u), Offset(28.5f * u, 20 * u), 2 * u)
}
