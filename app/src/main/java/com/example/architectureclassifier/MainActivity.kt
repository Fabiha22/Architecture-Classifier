package com.example.architectureclassifier

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import com.google.android.material.button.MaterialButton
import org.tensorflow.lite.support.image.TensorImage
import org.tensorflow.lite.task.vision.classifier.Classifications
import org.tensorflow.lite.task.vision.classifier.ImageClassifier
import java.io.InputStream
import java.util.concurrent.Executors
import kotlin.math.abs

class MainActivity : AppCompatActivity() {

    // UI elements - using correct types
    private lateinit var btnCapture: MaterialButton
    private lateinit var btnUpload: MaterialButton
    private lateinit var btnAnalyze: Button
    private lateinit var tvResult: TextView
    private lateinit var progressConfidence: ProgressBar
    private lateinit var tvConfidence: TextView
    private lateinit var confidenceLayout: LinearLayout
    private lateinit var ivUploadedImage: ImageView
    private lateinit var optionsCard: androidx.cardview.widget.CardView
    private lateinit var imageCard: androidx.cardview.widget.CardView
    private lateinit var actionButtons: LinearLayout
    private lateinit var btnNewAnalysis: Button
    private lateinit var btnShare: Button

    private var classifier: ImageClassifier? = null
    private var isProcessing: Boolean = false
    private var uploadedBitmap: Bitmap? = null
    private var labelList: List<String> = emptyList()

    companion object {
        private const val REQUEST_CODE_PERMISSIONS = 10
        private const val PICK_IMAGE_REQUEST = 100
        private const val REQUEST_IMAGE_CAPTURE = 101
        private val REQUIRED_PERMISSIONS = arrayOf(Manifest.permission.CAMERA)
        private const val TAG = "ArchitectureClassifier"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        initializeViews()
        setupClickListeners()
        loadLabels()
        checkCameraPermission()
    }

    private fun initializeViews() {
        try {
            // Basic views
            btnCapture = findViewById(R.id.btn_capture)
            btnUpload = findViewById(R.id.btn_upload)
            tvResult = findViewById(R.id.tv_result)
            progressConfidence = findViewById(R.id.progress_confidence)
            tvConfidence = findViewById(R.id.tv_confidence)
            confidenceLayout = findViewById(R.id.confidence_layout)

            // Upload and action views
            btnAnalyze = findViewById(R.id.btn_analyze)
            ivUploadedImage = findViewById(R.id.iv_uploaded_image)
            actionButtons = findViewById(R.id.action_buttons)
            optionsCard = findViewById(R.id.options_card)
            imageCard = findViewById(R.id.image_card)
            btnNewAnalysis = findViewById(R.id.btn_new_analysis)
            btnShare = findViewById(R.id.btn_share)

            // Hide sections initially
            imageCard.isVisible = false
            btnAnalyze.isVisible = false
            confidenceLayout.isVisible = false
            actionButtons.isVisible = false

            Log.d(TAG, "All views initialized successfully")

        } catch (e: Exception) {
            Log.e(TAG, "Error initializing views: ${e.message}")
            Toast.makeText(this, "Error initializing app", Toast.LENGTH_SHORT).show()
        }
    }

    private fun setupClickListeners() {
        btnCapture.setOnClickListener {
            if (checkCameraPermission()) {
                openCamera()
            }
        }

        btnUpload.setOnClickListener {
            openImagePicker()
        }

        btnAnalyze.setOnClickListener {
            uploadedBitmap?.let { bitmap ->
                analyzeImage(bitmap)
            } ?: run {
                Toast.makeText(this, "Please select an image first", Toast.LENGTH_SHORT).show()
            }
        }

        btnNewAnalysis.setOnClickListener {
            resetToInitialState()
        }

        btnShare.setOnClickListener {
            shareResults()
        }
    }

    private fun checkCameraPermission(): Boolean {
        return when {
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED -> {
                true
            }
            else -> {
                ActivityCompat.requestPermissions(
                    this,
                    REQUIRED_PERMISSIONS,
                    REQUEST_CODE_PERMISSIONS
                )
                false
            }
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_CODE_PERMISSIONS) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                Toast.makeText(this, "Camera permission granted", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(
                    this,
                    "Camera permission is required to take photos",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun openCamera() {
        if (isProcessing) {
            Toast.makeText(this, "Please wait, processing current image...", Toast.LENGTH_SHORT).show()
            return
        }

        try {
            val takePictureIntent = Intent(MediaStore.ACTION_IMAGE_CAPTURE)
            if (takePictureIntent.resolveActivity(packageManager) != null) {
                startActivityForResult(takePictureIntent, REQUEST_IMAGE_CAPTURE)
            } else {
                Toast.makeText(this, "No camera app available", Toast.LENGTH_SHORT).show()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error opening camera: ${e.message}")
            Toast.makeText(this, "Error opening camera", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openImagePicker() {
        if (isProcessing) {
            Toast.makeText(this, "Please wait, processing current image...", Toast.LENGTH_SHORT).show()
            return
        }

        try {
            val intent = Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
            intent.type = "image/*"
            startActivityForResult(intent, PICK_IMAGE_REQUEST)
        } catch (e: Exception) {
            Toast.makeText(this, "Error opening image picker", Toast.LENGTH_SHORT).show()
            Log.e(TAG, "Error opening image picker: ${e.message}")
        }
    }

    private fun analyzeImage(bitmap: Bitmap) {
        isProcessing = true
        tvResult.text = "🔄 Analyzing image..."
        confidenceLayout.isVisible = false
        btnAnalyze.isEnabled = false

        Thread {
            try {
                // === FIRST: CHECK IF IMAGE CONTAINS HUMANS ===
                if (containsHumanFace(bitmap)) {
                    runOnUiThread {
                        tvResult.text = "🙅‍♂️ This appears to be a person, not architecture\n\nPlease upload a photo of a building or structure instead"
                        confidenceLayout.isVisible = false
                        isProcessing = false
                        btnAnalyze.isEnabled = true
                        actionButtons.isVisible = true
                    }
                    return@Thread
                }

                // === ONLY THEN: USE YOUR ARCHITECTURE MODEL ===
                if (classifier == null) {
                    initializeClassifier()
                }

                val resizedBitmap = Bitmap.createScaledBitmap(bitmap, 224, 224, true)
                val tfImage = TensorImage.fromBitmap(resizedBitmap)
                val results: List<Classifications> = classifier!!.classify(tfImage)

                runOnUiThread {
                    updateResults(results)
                    isProcessing = false
                    btnAnalyze.isEnabled = true
                    actionButtons.isVisible = true
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error analyzing image: ${e.message}", e)
                runOnUiThread {
                    tvResult.text = "❌ Error analyzing image\nPlease try another image"
                    confidenceLayout.isVisible = false
                    isProcessing = false
                    btnAnalyze.isEnabled = true
                }
            }
        }.start()
    }

    // Simple human face detection based on image characteristics
    private fun containsHumanFace(bitmap: Bitmap): Boolean {
        try {
            // Method 1: Check image metadata and characteristics
            val width = bitmap.width
            val height = bitmap.height

            // Human portraits are often close-up with specific aspect ratios
            val aspectRatio = width.toFloat() / height.toFloat()

            // Common portrait aspect ratios (close to 3:4 or 4:5)
            val isPortraitRatio = aspectRatio >= 0.6f && aspectRatio <= 0.9f

            // Check if image has high detail in center (common for faces)
            val centerCrop = Bitmap.createBitmap(bitmap, width/4, height/4, width/2, height/2)
            val centerDetail = calculateImageDetail(centerCrop)

            // If it looks like a portrait and has high center detail, likely a face
            if (isPortraitRatio && centerDetail > 0.7f) {
                Log.d(TAG, "Detected potential human face: portrait ratio + high center detail")
                return true
            }

            // Method 2: Check color distribution (skin tones)
            if (hasSkinTones(bitmap)) {
                Log.d(TAG, "Detected potential human: skin tones present")
                return true
            }

        } catch (e: Exception) {
            Log.e(TAG, "Error in face detection: ${e.message}")
        }

        return false
    }













    

    private fun calculateImageDetail(bitmap: Bitmap): Float {
        // Simple edge detection approximation
        var detailScore = 0f
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)

        // Simple gradient calculation (very basic)
        for (i in 1 until pixels.size - 1) {
            val brightness1 = getBrightness(pixels[i-1])
            val brightness2 = getBrightness(pixels[i+1])
            val diff = abs(brightness1 - brightness2)
            if (diff > 30) { // Threshold for edge detection
                detailScore += 1f
            }
        }

        return detailScore / pixels.size
    }

    private fun getBrightness(color: Int): Int {
        val r = (color shr 16) and 0xFF
        val g = (color shr 8) and 0xFF
        val b = color and 0xFF
        return (r + g + b) / 3
    }

    private fun hasSkinTones(bitmap: Bitmap): Boolean {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)

        var skinTonePixels = 0
        for (color in pixels) {
            val r = (color shr 16) and 0xFF
            val g = (color shr 8) and 0xFF
            val b = color and 0xFF

            // Basic skin tone detection (RGB ranges for human skin)
            if (r > 95 && g > 40 && b > 20 &&
                r > g && r > b &&
                abs(r - g) > 15 &&
                r - g < 80) {
                skinTonePixels++
            }
        }

        val skinPercentage = skinTonePixels.toFloat() / pixels.size
        return skinPercentage > 0.2f // If more than 20% pixels are skin tones
    }
    private fun initializeClassifier() {
        try {
            val options = ImageClassifier.ImageClassifierOptions.builder()
                .setMaxResults(1)
                .setScoreThreshold(0.1f)
                .build()

            classifier = ImageClassifier.createFromFileAndOptions(
                this,
                "model.tflite",
                options
            )
            Log.d(TAG, "Model loaded successfully")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load model: ${e.message}", e)
            throw e
        }
    }

    private fun updateResults(results: List<Classifications>) {
        Log.d(TAG, "Results received: ${results.size}")

        if (results.isNotEmpty() && results[0].categories.isNotEmpty()) {
            val topCategory = results[0].categories[0]
            val confidence = (topCategory.score * 100).toInt()
            val confidencePercent = "%.1f".format(topCategory.score * 100)

            val labelIndex = topCategory.label.toIntOrNull() ?: 0
            val architectureName = if (labelList.isNotEmpty() && labelIndex < labelList.size) {
                labelList[labelIndex]
            } else {
                "Architecture Style $labelIndex"
            }

            // === ENHANCED FILTERING FOR NON-ARCHITECTURE IMAGES ===
            if (!isValidArchitectureResult(architectureName, topCategory.score)) {
                tvResult.text = "🙅‍♂️ This doesn't appear to be architectural content\n\nDetected: ${architectureName}\nConfidence: ${confidencePercent}%\n\nPlease upload a clear photo of a building or structure"
                confidenceLayout.isVisible = false
                actionButtons.isVisible = true
                return
            }

            val styleEmoji = getArchitectureEmoji(architectureName)
            val output = "$styleEmoji $architectureName\n\nConfidence: $confidencePercent%"
            tvResult.text = output

            progressConfidence.progress = confidence
            tvConfidence.text = "$confidence%"
            confidenceLayout.isVisible = true

            val color = when {
                confidence > 70 -> "#38A169"
                confidence > 40 -> "#D69E2E"
                else -> "#E53E3E"
            }
            progressConfidence.progressTintList = android.content.res.ColorStateList.valueOf(
                android.graphics.Color.parseColor(color)
            )

            showSuccessMessage(architectureName, confidence)
        } else {
            tvResult.text = "🤔 Could not identify architecture style\nTry a clearer image"
            confidenceLayout.isVisible = false
        }
    }

    // === NEW FUNCTION: VALIDATE IF RESULT IS ACTUALLY ARCHITECTURE ===
    private fun isValidArchitectureResult(architectureName: String, confidence: Float): Boolean {
        // Rule 1: Check confidence threshold - if too low, reject
        if (confidence < 0.7f) {
            Log.d(TAG, "Rejected: Confidence too low - $confidence")
            return false
        }

        // Rule 2: Check for suspicious patterns that indicate non-architecture
        val lowerCaseName = architectureName.lowercase()

        // If confidence is extremely high (>95%) but it's a common misclassification, be suspicious
        if (confidence > 0.95f) {
            Log.w(TAG, "Warning: Extremely high confidence detected - $confidence")
            // You might want to add additional checks here
        }

        // Rule 3: Check if the detected class makes sense for architecture
        // Add any known problematic classes that your model misclassifies
        val suspiciousPatterns = listOf(
            "person", "human", "face", "portrait", "man", "woman", "people",
            "animal", "dog", "cat", "car", "vehicle", "food", "nature",
            "tree", "sky", "water", "abstract", "texture", "pattern"
        )

        for (pattern in suspiciousPatterns) {
            if (lowerCaseName.contains(pattern)) {
                Log.d(TAG, "Rejected: Contains suspicious pattern - $pattern")
                return false
            }
        }

        // Rule 4: Check if it's actually an architecture-related term
        val architecturePatterns = listOf(
            "gothic", "modern", "islamic", "american", "european",
            "architecture", "building", "structure", "temple", "church",
            "mosque", "cathedral", "palace", "castle", "monument"
        )

        var isArchitecture = false
        for (pattern in architecturePatterns) {
            if (lowerCaseName.contains(pattern)) {
                isArchitecture = true
                break
            }
        }

        if (!isArchitecture) {
            Log.d(TAG, "Rejected: Not recognized as architecture - $architectureName")
            return false
        }

        return true
    }

    private fun getArchitectureEmoji(architectureName: String): String {
        return when {
            architectureName.contains("gothic", true) -> "🏰"
            architectureName.contains("modern", true) -> "🏢"
            architectureName.contains("islamic", true) -> "🕌"
            architectureName.contains("american", true) -> "🗽"
            architectureName.contains("european", true) -> "🏛️"
            else -> "🏗️"
        }
    }

    private fun showSuccessMessage(architectureName: String, confidence: Int) {
        val message = when {
            confidence > 80 -> "✅ High confidence! This is $architectureName"
            confidence > 60 -> "✅ Good match! This appears to be $architectureName"
            confidence > 40 -> "⚠️ Likely $architectureName"
            else -> "❓ Possibly $architectureName"
        }
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun shareResults() {
        val shareText = tvResult.text.toString()
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "Architecture Classification Result:\n\n$shareText")
        }
        startActivity(Intent.createChooser(intent, "Share Results"))
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)

        when (requestCode) {
            PICK_IMAGE_REQUEST -> {
                if (resultCode == RESULT_OK && data != null) {
                    handleImageSelection(data.data)
                }
            }
            REQUEST_IMAGE_CAPTURE -> {
                if (resultCode == RESULT_OK && data != null) {
                    handleCameraImage(data)
                } else if (resultCode == RESULT_CANCELED) {
                    Toast.makeText(this, "Camera cancelled", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun handleImageSelection(selectedImage: Uri?) {
        if (selectedImage != null) {
            try {
                val inputStream: InputStream? = contentResolver.openInputStream(selectedImage)
                val bitmap = BitmapFactory.decodeStream(inputStream)
                inputStream?.close()

                if (bitmap != null) {
                    setImageForAnalysis(bitmap)
                    Log.d(TAG, "Image loaded successfully: ${bitmap.width}x${bitmap.height}")
                } else {
                    Toast.makeText(this, "Error loading image", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error loading image: ${e.message}")
                Toast.makeText(this, "Error loading image", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun handleCameraImage(data: Intent) {
        try {
            val imageBitmap = data.extras?.get("data") as? Bitmap
            if (imageBitmap != null) {
                setImageForAnalysis(imageBitmap)
                Toast.makeText(this, "Photo captured! Tap 'Analyze Image' to classify", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "Error capturing image", Toast.LENGTH_SHORT).show()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error processing camera image: ${e.message}")
            Toast.makeText(this, "Error processing image", Toast.LENGTH_SHORT).show()
        }
    }

    private fun setImageForAnalysis(bitmap: Bitmap) {
        uploadedBitmap = bitmap

        optionsCard.isVisible = false
        imageCard.isVisible = true
        actionButtons.isVisible = false
        ivUploadedImage.setImageBitmap(bitmap)
        btnAnalyze.isVisible = true

        // Enhanced user guidance
        tvResult.text = "✅ Image loaded!\n\n🏛️ For best results:\n• Capture entire buildings/structures\n• Avoid portraits, selfies, or people\n• Ensure good lighting and focus\n• Center the architectural subject\n\nTap 'Analyze Image' to classify"
        confidenceLayout.isVisible = false
    }

    private fun resetToInitialState() {
        uploadedBitmap = null
        optionsCard.isVisible = true
        imageCard.isVisible = false
        confidenceLayout.isVisible = false
        btnAnalyze.isVisible = false
        actionButtons.isVisible = false
        tvResult.text = "Select an option above to analyze architecture"
    }

    private fun loadLabels() {
        try {
            val inputStream = assets.open("labels.txt")
            labelList = inputStream.bufferedReader().useLines { lines ->
                lines.map { it.trim() }.filter { it.isNotEmpty() }.toList()
            }
            Log.d(TAG, "Labels loaded: ${labelList.size} labels")
        } catch (e: Exception) {
            Log.e(TAG, "Error loading labels: ${e.message}")
            labelList = listOf(
                "Gothic Architecture",
                "Modern Architecture",
                "Islamic Architecture",
                "American Architecture",
                "European Architecture"
            )
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        classifier?.close()
    }

    override fun onBackPressed() {
        if (imageCard.isVisible) {
            resetToInitialState()
        } else {
            super.onBackPressed()
        }
    }
}