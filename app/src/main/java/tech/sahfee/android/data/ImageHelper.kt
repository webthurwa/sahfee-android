package tech.sahfee.android.data

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import tech.sahfee.android.crypto.JpegProofExtractor
import tech.sahfee.android.crypto.PerceptualHash
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Handles reading images shared via Android content:// URIs, computing on-device 64-bit pHash,
 * extracting invisible SAHFEE:v1 JPEG receipts, and exporting clean protected JPEGs to Gallery / Share Sheet.
 */
object ImageHelper {
    data class PreparedImage(
        val previewBitmap: Bitmap,
        val jpegDataUrl: String,
        val pHashHex: String,
        val embeddedProof: SignedProof?,
        val visualDescriptor: VisualDescriptor,
    )

    fun loadAndAnalyze(context: Context, uri: Uri, maxDimension: Int = 1280): PreparedImage {
        val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("Could not read shared photo.")

        // 1. Inspect original untouched bytes first for invisible SAHFEE:v1 COM receipt
        val embeddedProof = JpegProofExtractor.extract(rawBytes)

        // 2. Decode and apply EXIF rotation so visual pHash matches what the human eye sees
        val decoded = decodeSampledBitmap(rawBytes, maxDimension)
            ?: throw IllegalStateException("Unsupported or corrupted image file.")
        val rotated = applyExifOrientation(rawBytes, decoded)

        // 3. Compute exact 64-bit DCT perceptual hash & VisualDescriptor matching Sahfee Server
        val pHash = PerceptualHash.computeFromBitmap(rotated)
        val visualDescriptor = VisualDescriptorExtractor.extractFromBitmap(rotated)

        // 4. Preserve original bytes if already a clean SAHFEE:v1 JPEG; otherwise encode clean JPEG
        val jpegDataUrl = if (embeddedProof != null && rawBytes.size <= 6 * 1024 * 1024) {
            "data:image/jpeg;base64,${Base64.encodeToString(rawBytes, Base64.NO_WRAP)}"
        } else {
            val out = ByteArrayOutputStream()
            rotated.compress(Bitmap.CompressFormat.JPEG, 88, out)
            "data:image/jpeg;base64,${Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)}"
        }

        return PreparedImage(
            previewBitmap = rotated,
            jpegDataUrl = jpegDataUrl,
            pHashHex = pHash.hex,
            embeddedProof = embeddedProof,
            visualDescriptor = visualDescriptor,
        )
    }

    /**
     * Saves a clean self-verifying JPEG (with invisible SAHFEE:v1 receipt) into the device Gallery
     * under Pictures/Sahfee so the seller can post it anywhere with zero watermarks.
     */
    fun saveCleanJpegToGallery(
        context: Context,
        selfVerifyingDataUrl: String,
        proofId: String,
    ): Uri? {
        val bytes = decodeDataUrlBytes(selfVerifyingDataUrl)
        val fileName = "Sahfee_${proofId}.jpg"
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Sahfee")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        resolver.openOutputStream(uri)?.use { it.write(bytes) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        }
        return uri
    }

    /**
     * Writes the clean self-verifying JPEG into app cache and returns a FileProvider content:// URI
     * for instant onward sharing to Facebook Marketplace, WhatsApp, Jiji, etc.
     */
    fun writeTempShareableJpeg(
        context: Context,
        selfVerifyingDataUrl: String,
        proofId: String,
    ): Uri {
        val bytes = decodeDataUrlBytes(selfVerifyingDataUrl)
        val dir = File(context.cacheDir, "sahfee_exports").apply { mkdirs() }
        val file = File(dir, "Sahfee_${proofId}.jpg")
        file.writeBytes(bytes)
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    /**
     * Writes one or more self-verifying JPEGs to app cache and builds a ready-to-launch
     * Android Share Intent (ACTION_SEND or ACTION_SEND_MULTIPLE) with read URI grants
     * so sellers can post straight to marketplaces or WhatsApp without duplicating Gallery files.
     */
    fun buildShareVerifiedPhotosIntent(
        context: Context,
        images: List<Pair<String, String>>,
        proofUrl: String,
    ): Intent {
        val uris = ArrayList<Uri>(images.size)
        images.forEach { (proofId, dataUrl) ->
            uris.add(writeTempShareableJpeg(context, dataUrl, proofId))
        }
        require(uris.isNotEmpty()) { "No verified photos available to share." }

        val clip = ClipData.newRawUri("Verified Photo", uris.first())
        for (i in 1 until uris.size) {
            clip.addItem(ClipData.Item(uris[i]))
        }

        return if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = "image/jpeg"
                putExtra(Intent.EXTRA_STREAM, uris.first())
                putExtra(Intent.EXTRA_TEXT, "Verify photo: $proofUrl")
                clipData = clip
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "image/jpeg"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                putExtra(Intent.EXTRA_TEXT, "Verify photos: $proofUrl")
                clipData = clip
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
    }

    /**
     * Creates a temporary FileProvider content:// URI for capturing a 1 Live Anchor Shot
     * via Android's native Camera (`ActivityResultContracts.TakePicture`).
     */
    fun createCameraCaptureUri(context: Context): Uri {
        val dir = File(context.cacheDir, "sahfee_exports").apply { mkdirs() }
        val file = File(dir, "live_anchor_${System.currentTimeMillis()}.jpg")
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    private fun decodeDataUrlBytes(dataUrl: String): ByteArray {
        val base64 = dataUrl.substringAfter(",", dataUrl)
        return Base64.decode(base64, Base64.DEFAULT)
    }

    private fun decodeSampledBitmap(bytes: ByteArray, maxDim: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val maxOrig = max(bounds.outWidth, bounds.outHeight)
        var sample = 1
        while (maxOrig / (sample * 2) >= maxDim) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
        val curMax = max(raw.width, raw.height)
        if (curMax <= maxDim) return raw
        val scale = maxDim.toFloat() / curMax.toFloat()
        val scaled = Bitmap.createScaledBitmap(
            raw,
            max(1, (raw.width * scale).roundToInt()),
            max(1, (raw.height * scale).roundToInt()),
            true,
        )
        if (scaled !== raw) raw.recycle()
        return scaled
    }

    private fun applyExifOrientation(bytes: ByteArray, bitmap: Bitmap): Bitmap {
        val orientation = runCatching {
            ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            else -> return bitmap
        }

        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated !== bitmap) bitmap.recycle()
        return rotated
    }
}
