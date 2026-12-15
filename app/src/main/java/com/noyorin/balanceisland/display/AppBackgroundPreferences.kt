package com.noyorin.balanceisland.display

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import androidx.compose.runtime.Immutable
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

enum class AppDesignStyle {
    LIQUID_GLASS,
    MATERIAL_3
}

enum class AppThemeMode {
    SYSTEM,
    DARK,
    LIGHT
}

enum class AppThemeColorPreset {
    NEUTRAL,
    CLASSY,
    GEEK,
    MIST,
    FOREST,
    SAKURA,
    CUSTOM
}

@Immutable
data class AppAppearanceConfig(
    val designStyle: AppDesignStyle = AppDesignStyle.LIQUID_GLASS,
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val colorPreset: AppThemeColorPreset = AppThemeColorPreset.NEUTRAL,
    val customAccentHue: Float = AppBackgroundPreferences.DEFAULT_CUSTOM_ACCENT_HUE,
    val customImageEnabled: Boolean = false,
    val customImagePath: String? = null,
    val customImageVersion: Long = 0L,
    val dimAlpha: Float = AppBackgroundPreferences.DEFAULT_DIM_ALPHA,
    val frostIntensity: Float = AppBackgroundPreferences.DEFAULT_FROST_INTENSITY
)

/** Manages UI design language (Liquid Glass / Material 3), theme mode, and optional custom backdrop image. */
class AppBackgroundPreferences(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _configFlow by lazy { MutableStateFlow(readConfig()) }
    val configFlow: StateFlow<AppAppearanceConfig> get() = _configFlow.asStateFlow()

    fun currentConfig(): AppAppearanceConfig = readConfig()

    fun setDesignStyle(style: AppDesignStyle) {
        prefs.edit { putString(KEY_DESIGN_STYLE, style.name) }
        _configFlow.value = _configFlow.value.copy(designStyle = style)
    }

    fun setThemeMode(mode: AppThemeMode) {
        prefs.edit { putString(KEY_THEME_MODE, mode.name) }
        _configFlow.value = _configFlow.value.copy(themeMode = mode)
    }

    fun setDimAlpha(alpha: Float) {
        val clamped = clampDimAlpha(alpha)
        prefs.edit { putFloat(KEY_DIM_ALPHA, clamped) }
        _configFlow.value = _configFlow.value.copy(dimAlpha = clamped)
    }

    fun setFrostIntensity(intensity: Float) {
        val clamped = clampFrostIntensity(intensity)
        prefs.edit { putFloat(KEY_FROST_INTENSITY, clamped) }
        _configFlow.value = _configFlow.value.copy(frostIntensity = clamped)
    }

    fun setColorPreset(preset: AppThemeColorPreset) {
        prefs.edit { putString(KEY_COLOR_PRESET, preset.name) }
        _configFlow.value = _configFlow.value.copy(colorPreset = preset)
    }

    fun setCustomAccentHue(hue: Float) {
        val clamped = clampAccentHue(hue)
        prefs.edit {
            putString(KEY_COLOR_PRESET, AppThemeColorPreset.CUSTOM.name)
            putFloat(KEY_CUSTOM_ACCENT_HUE, clamped)
        }
        _configFlow.value = _configFlow.value.copy(
            colorPreset = AppThemeColorPreset.CUSTOM,
            customAccentHue = clamped
        )
    }

    /**
     * Decodes [uri] using ImageDecoder on API 28+ (handling EXIF, HEIC/AVIF/WebP/PNG/JPEG) or
     * a single-copy temp-file fallback on older APIs, downsamples to [MAX_IMAGE_EDGE_PX], and
     * persists a private JPEG copy inside app storage.
     */
    fun saveCustomImageFromUri(uri: Uri): Boolean {
        val bitmap = decodeAndScaleFromUri(uri) ?: return false
        val targetFile = customImageFile()
        val tempOut = File(appContext.filesDir, "$CUSTOM_IMAGE_FILE_NAME.tmp")
        return try {
            FileOutputStream(tempOut).use { out ->
                check(bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)) {
                    "Bitmap compress failed"
                }
            }
            if (targetFile.exists()) {
                targetFile.delete()
            }
            if (!tempOut.renameTo(targetFile)) {
                tempOut.copyTo(targetFile, overwrite = true)
                tempOut.delete()
            }
            val version = System.currentTimeMillis()
            prefs.edit {
                putBoolean(KEY_CUSTOM_IMAGE_ENABLED, true)
                putString(KEY_CUSTOM_IMAGE_PATH, targetFile.absolutePath)
                putLong(KEY_CUSTOM_IMAGE_VERSION, version)
            }
            _configFlow.value = readConfig()
            true
        } catch (_: Throwable) {
            tempOut.delete()
            false
        } finally {
            bitmap.recycle()
        }
    }

    fun clearCustomImage() {
        customImageFile().delete()
        prefs.getString(KEY_CUSTOM_IMAGE_PATH, null)
            ?.let(::File)
            ?.takeIf { it.exists() }
            ?.delete()

        prefs.edit {
            putBoolean(KEY_CUSTOM_IMAGE_ENABLED, false)
            remove(KEY_CUSTOM_IMAGE_PATH)
            remove(KEY_CUSTOM_IMAGE_VERSION)
        }
        _configFlow.value = readConfig()
    }

    private fun decodeAndScaleFromUri(uri: Uri): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val decoded = runCatching {
                val source = ImageDecoder.createSource(appContext.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val (targetW, targetH) = computeTargetSize(
                        info.size.width,
                        info.size.height,
                        MAX_IMAGE_EDGE_PX
                    )
                    decoder.setTargetSize(targetW, targetH)
                }
            }.getOrNull()
            if (decoded != null) return decoded
        }
        return decodeViaSingleTempCopy(uri)
    }

    private fun decodeViaSingleTempCopy(uri: Uri): Bitmap? {
        val tempInput = File(appContext.cacheDir, "bg_import_${System.currentTimeMillis()}.tmp")
        return try {
            appContext.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempInput).use { output ->
                    input.copyTo(output)
                }
            } ?: return null

            val rotationDegrees = runCatching {
                exifRotationDegrees(
                    ExifInterface(tempInput.absolutePath).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                )
            }.getOrDefault(0)

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(tempInput.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                return null
            }

            val decodeOptions = BitmapFactory.Options().apply {
                inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, MAX_IMAGE_EDGE_PX)
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = BitmapFactory.decodeFile(tempInput.absolutePath, decodeOptions)
                ?: return null
            val normalized = normalizeBitmap(decoded, rotationDegrees, MAX_IMAGE_EDGE_PX)
            if (normalized !== decoded) {
                decoded.recycle()
            }
            normalized
        } catch (_: Throwable) {
            null
        } finally {
            tempInput.delete()
        }
    }

    private fun readConfig(): AppAppearanceConfig {
        val storedPath = prefs.getString(KEY_CUSTOM_IMAGE_PATH, null)
            ?.takeIf { it.isNotBlank() && File(it).exists() }
        val customEnabled = prefs.getBoolean(KEY_CUSTOM_IMAGE_ENABLED, false) && storedPath != null
        return AppAppearanceConfig(
            designStyle = enumPreference(KEY_DESIGN_STYLE, AppDesignStyle.LIQUID_GLASS),
            themeMode = enumPreference(KEY_THEME_MODE, AppThemeMode.SYSTEM),
            colorPreset = enumPreference(KEY_COLOR_PRESET, AppThemeColorPreset.NEUTRAL),
            customAccentHue = clampAccentHue(prefs.getFloat(KEY_CUSTOM_ACCENT_HUE, DEFAULT_CUSTOM_ACCENT_HUE)),
            customImageEnabled = customEnabled,
            customImagePath = storedPath,
            customImageVersion = prefs.getLong(KEY_CUSTOM_IMAGE_VERSION, 0L),
            dimAlpha = clampDimAlpha(prefs.getFloat(KEY_DIM_ALPHA, DEFAULT_DIM_ALPHA)),
            frostIntensity = clampFrostIntensity(prefs.getFloat(KEY_FROST_INTENSITY, DEFAULT_FROST_INTENSITY))
        )
    }

    private inline fun <reified T : Enum<T>> enumPreference(key: String, fallback: T): T =
        runCatching {
            enumValueOf<T>(prefs.getString(key, null) ?: fallback.name)
        }.getOrDefault(fallback)

    private fun customImageFile(): File = File(appContext.filesDir, CUSTOM_IMAGE_FILE_NAME)

    private fun normalizeBitmap(bitmap: Bitmap, rotationDegrees: Int, maxEdge: Int): Bitmap {
        val maxSide = max(bitmap.width, bitmap.height)
        val scale = if (maxSide > maxEdge) maxEdge.toFloat() / maxSide.toFloat() else 1f
        if (rotationDegrees == 0 && scale >= 1f) {
            return bitmap
        }
        val matrix = Matrix().apply {
            if (rotationDegrees != 0) {
                postRotate(rotationDegrees.toFloat())
            }
            if (scale < 1f) {
                postScale(scale, scale)
            }
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun exifRotationDegrees(orientation: Int): Int = when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90
        ExifInterface.ORIENTATION_ROTATE_180 -> 180
        ExifInterface.ORIENTATION_ROTATE_270 -> 270
        else -> 0
    }

    companion object {
        private const val PREFS_NAME = "app_appearance_settings"
        private const val KEY_DESIGN_STYLE = "app_design_style"
        private const val KEY_THEME_MODE = "app_theme_mode"
        private const val KEY_COLOR_PRESET = "app_theme_color_preset"
        private const val KEY_CUSTOM_ACCENT_HUE = "app_custom_accent_hue"
        private const val KEY_CUSTOM_IMAGE_ENABLED = "custom_background_enabled"
        private const val KEY_CUSTOM_IMAGE_PATH = "custom_background_path"
        private const val KEY_CUSTOM_IMAGE_VERSION = "custom_background_version"
        private const val KEY_DIM_ALPHA = "background_dim_alpha"
        private const val KEY_FROST_INTENSITY = "glass_frost_intensity"
        private const val CUSTOM_IMAGE_FILE_NAME = "custom_background.jpg"
        private const val MAX_IMAGE_EDGE_PX = 1600
        private const val JPEG_QUALITY = 90
        const val DEFAULT_DIM_ALPHA = 0.25f
        const val MIN_DIM_ALPHA = 0f
        const val MAX_DIM_ALPHA = 0.65f
        const val DEFAULT_FROST_INTENSITY = 0.45f
        const val MIN_FROST_INTENSITY = 0f
        const val MAX_FROST_INTENSITY = 0.70f
        const val DEFAULT_CUSTOM_ACCENT_HUE = 220f
        const val MIN_ACCENT_HUE = 0f
        const val MAX_ACCENT_HUE = 360f

        fun computeTargetSize(width: Int, height: Int, maxEdge: Int): Pair<Int, Int> {
            if (width <= 0 || height <= 0 || maxEdge <= 0) return 1 to 1
            val longest = max(width, height)
            if (longest <= maxEdge) return width to height
            val scale = maxEdge.toFloat() / longest.toFloat()
            return (width * scale).roundToInt().coerceAtLeast(1) to
                (height * scale).roundToInt().coerceAtLeast(1)
        }

        fun calculateInSampleSize(width: Int, height: Int, maxEdge: Int): Int {
            if (width <= 0 || height <= 0 || maxEdge <= 0) return 1
            var sampleSize = 1
            val longest = max(width, height)
            while ((longest / sampleSize) > maxEdge * 2) {
                sampleSize *= 2
            }
            if (longest / sampleSize > maxEdge && (longest / (sampleSize * 2)) >= maxEdge) {
                sampleSize *= 2
            }
            return sampleSize.coerceAtLeast(1)
        }

        fun clampDimAlpha(alpha: Float): Float {
            if (alpha.isNaN()) return DEFAULT_DIM_ALPHA
            val clamped = alpha.coerceIn(MIN_DIM_ALPHA, MAX_DIM_ALPHA)
            return (clamped * 100f).roundToInt() / 100f
        }

        fun clampFrostIntensity(intensity: Float): Float {
            if (intensity.isNaN()) return DEFAULT_FROST_INTENSITY
            val clamped = intensity.coerceIn(MIN_FROST_INTENSITY, MAX_FROST_INTENSITY)
            return (clamped * 100f).roundToInt() / 100f
        }

        fun clampAccentHue(hue: Float): Float {
            if (hue.isNaN()) return DEFAULT_CUSTOM_ACCENT_HUE
            return hue.coerceIn(MIN_ACCENT_HUE, MAX_ACCENT_HUE).roundToInt().toFloat()
        }
    }
}
