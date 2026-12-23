package com.pixelclear.enhancer

import android.annotation.SuppressLint
import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.MotionEvent
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.pixelclear.enhancer.databinding.ActivityMainBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.OutputStream

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private var originalBitmap: Bitmap? = null
    private var enhancedBitmap: Bitmap? = null

    private val pickImageLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let { loadSelectedImage(it) }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnSelect.setOnClickListener {
            pickImageLauncher.launch("image/*")
        }

        binding.sliderSharpness.addOnChangeListener { _, value, _ ->
            binding.tvSharpnessLabel.text = "Pixel Clarity: ${value.toInt()}%"
        }

        binding.btnEnhance.setOnClickListener {
            processImage()
        }

        binding.btnSave.setOnClickListener {
            enhancedBitmap?.let { saveBitmapToGallery(it) }
        }

        binding.btnCompare.setOnTouchListener { _, event ->
            val orig = originalBitmap ?: return@setOnTouchListener false
            val enh = enhancedBitmap ?: return@setOnTouchListener false

            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    binding.ivPreview.setZoomBitmap(orig, resetZoom = false)
                    binding.tvCompareBadge.text = "ORIGINAL"
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    binding.ivPreview.setZoomBitmap(enh, resetZoom = false)
                    binding.tvCompareBadge.text = "ENHANCED HD"
                    true
                }
                else -> false
            }
        }
    }

    private fun loadSelectedImage(uri: Uri) {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val decoded = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val source = ImageDecoder.createSource(contentResolver, uri)
                    ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                        decoder.isMutableRequired = true
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    }
                } else {
                    @Suppress("DEPRECATION")
                    MediaStore.Images.Media.getBitmap(contentResolver, uri)
                }

                withContext(Dispatchers.Main) {
                    originalBitmap = decoded
                    enhancedBitmap = null
                    binding.tvPlaceholder.visibility = View.GONE
                    binding.tvCompareBadge.visibility = View.VISIBLE
                    binding.tvCompareBadge.text = "ORIGINAL"
                    binding.ivPreview.setZoomBitmap(decoded, resetZoom = true)
                    binding.tvResolutionBadge.text = "${decoded.width} × ${decoded.height}"
                    binding.btnEnhance.isEnabled = true
                    binding.btnSave.isEnabled = false
                    binding.btnCompare.isEnabled = false
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@MainActivity, "Image load nahi ho payi", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun processImage() {
        val src = originalBitmap ?: return
        val scale = if (binding.toggleScale.checkedButtonId == R.id.btnScale3x) 3 else 2
        val clarity = binding.sliderSharpness.value.toInt()

        binding.progressBar.visibility = View.VISIBLE
        binding.btnEnhance.isEnabled = false
        binding.btnSelect.isEnabled = false

        lifecycleScope.launch(Dispatchers.Default) {
            val result = PixelEnhancer.enhanceImage(src, scaleFactor = scale, clarityPercent = clarity)

            withContext(Dispatchers.Main) {
                enhancedBitmap = result
                binding.progressBar.visibility = View.GONE
                binding.btnEnhance.isEnabled = true
                binding.btnSelect.isEnabled = true
                binding.btnSave.isEnabled = true
                binding.btnCompare.isEnabled = true
                binding.tvCompareBadge.text = "ENHANCED HD"
                binding.tvResolutionBadge.text = "${result.width} × ${result.height} (${scale}x)"
                binding.ivPreview.setZoomBitmap(result, resetZoom = true)
                Toast.makeText(this@MainActivity, "Pixels clear ho gaye!", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun saveBitmapToGallery(bitmap: Bitmap) {
        lifecycleScope.launch(Dispatchers.IO) {
            val filename = "PixelClear_${System.currentTimeMillis()}.png"
            var outputStream: OutputStream? = null
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, filename)
                        put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
                        put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/PixelClear")
                    }
                    val imageUri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    outputStream = imageUri?.let { contentResolver.openOutputStream(it) }
                } else {
                    @Suppress("DEPRECATION")
                    val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
                    if (!dir.exists()) dir.mkdirs()
                    val file = java.io.File(dir, filename)
                    outputStream = java.io.FileOutputStream(file)
                }

                outputStream?.use {
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
                }

                withContext(Dispatchers.Main) {
                    Toast.makeText(this@MainActivity, "Pictures/PixelClear mein save ho gayi!", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@MainActivity, "Save error: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}