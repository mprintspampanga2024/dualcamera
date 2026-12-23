package com.mprints.dualview

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.*
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {
    private lateinit var provider: ProcessCameraProvider
    private lateinit var frontPreview: PreviewView
    private lateinit var backPreview: PreviewView
    private lateinit var status: TextView
    private lateinit var resolution: Spinner
    private lateinit var executor: ExecutorService
    private var frontCapture: ImageCapture? = null
    private var backCapture: ImageCapture? = null
    private var frontVideo: VideoCapture<Recorder>? = null
    private var backVideo: VideoCapture<Recorder>? = null
    private var frontRecording: Recording? = null
    private var backRecording: Recording? = null
    private var isRecording = false
    private var selectedQuality = Quality.FHD
    private var flashOn = false

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (result[Manifest.permission.CAMERA] == true) startCamera()
        else showStatus("Camera permission is required.")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        executor = Executors.newSingleThreadExecutor()
        buildUi()
        requestPermissionsIfNeeded()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(12, 12, 16))
            setPadding(12, 12, 12, 12)
        }
        val title = TextView(this).apply {
            text = "M-PRINTS  •  DUAL VIEW"
            setTextColor(Color.WHITE); textSize = 20f; gravity = Gravity.CENTER
            setPadding(4, 8, 4, 12); typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        root.addView(title, LinearLayout.LayoutParams(-1, -2))

        val previewRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        frontPreview = makePreview()
        backPreview = makePreview()
        previewRow.addView(frontPreview, LinearLayout.LayoutParams(0, -1, 1f).apply { setMargins(2, 2, 4, 2) })
        previewRow.addView(backPreview, LinearLayout.LayoutParams(0, -1, 1f).apply { setMargins(4, 2, 2, 2) })
        root.addView(previewRow, LinearLayout.LayoutParams(-1, 0, 1f))
        val labels = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        labels.addView(label("FRONT CAMERA"), LinearLayout.LayoutParams(0, -2, 1f))
        labels.addView(label("BACK CAMERA"), LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(labels)

        val settings = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 8, 0, 4)
        }
        settings.addView(label("Resolution"), LinearLayout.LayoutParams(0, -2, 1f))
        resolution = Spinner(this)
        val choices = listOf("1080p", "720p", "480p")
        resolution.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, choices)
        resolution.setSelection(0)
        resolution.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: AdapterView<*>?) {}
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                selectedQuality = when(position) {
                    1 -> Quality.HD
                    2 -> Quality.SD
                    else -> Quality.FHD
                }
                if (::provider.isInitialized) startCamera()
            }
        }
        settings.addView(resolution, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(settings)

        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        buttons.addView(actionButton("PHOTO PAIR") { takeBothPhotos() }, LinearLayout.LayoutParams(0, 54, 1f))
        buttons.addView(actionButton("RECORD BOTH") { toggleRecording() }, LinearLayout.LayoutParams(0, 54, 1f))
        root.addView(buttons)
        val secondary = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        secondary.addView(actionButton("FLASH") { toggleFlash() }, LinearLayout.LayoutParams(0, 46, 1f))
        secondary.addView(actionButton("RESTART CAMERAS") { if (::provider.isInitialized) startCamera() }, LinearLayout.LayoutParams(0, 46, 1f))
        root.addView(secondary)
        status = TextView(this).apply {
            text = "Checking camera support…"; setTextColor(Color.LTGRAY); textSize = 12f
            gravity = Gravity.CENTER; setPadding(4, 10, 4, 4)
        }
        root.addView(status, LinearLayout.LayoutParams(-1, -2))
        setContentView(root)
    }

    private fun makePreview() = PreviewView(this).apply {
        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        scaleType = PreviewView.ScaleType.FILL_CENTER
        setBackgroundColor(Color.BLACK)
    }
    private fun label(value: String) = TextView(this).apply {
        text = value; textSize = 12f; gravity = Gravity.CENTER
        setTextColor(Color.WHITE); setPadding(4, 8, 4, 8)
    }
    private fun actionButton(value: String, action: () -> Unit) = Button(this).apply {
        text = value; textSize = 11f; setOnClickListener { action() }
    }

    private fun requestPermissionsIfNeeded() {
        val needed = mutableListOf(Manifest.permission.CAMERA)
        if (Build.VERSION.SDK_INT >= 33) needed.add(Manifest.permission.RECORD_AUDIO)
        else needed.add(Manifest.permission.RECORD_AUDIO)
        val missing = needed.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) startCamera() else permissionLauncher.launch(missing.toTypedArray())
    }

    private fun startCamera() {
        showStatus("Preparing simultaneous cameras…")
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            try {
                provider = future.get()
                val pair = provider.availableConcurrentCameraInfos.firstOrNull { infos ->
                    infos.any { it.lensFacing == CameraSelector.LENS_FACING_FRONT } &&
                    infos.any { it.lensFacing == CameraSelector.LENS_FACING_BACK }
                }
                if (pair == null) {
                    showStatus("This phone does not expose simultaneous front + rear camera support.")
                    return@addListener
                }
                val frontInfo = pair.first { it.lensFacing == CameraSelector.LENS_FACING_FRONT }
                val backInfo = pair.first { it.lensFacing == CameraSelector.LENS_FACING_BACK }

                val frontPreviewUseCase = Preview.Builder().build().also {
                    it.setSurfaceProvider(frontPreview.surfaceProvider)
                }
                val backPreviewUseCase = Preview.Builder().build().also {
                    it.setSurfaceProvider(backPreview.surfaceProvider)
                }
                val frontImage = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .setFlashMode(if (flashOn) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF)
                    .build()
                val backImage = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .setFlashMode(if (flashOn) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF)
                    .build()

                val frontRecorder = Recorder.Builder()
                    .setQualitySelector(QualitySelector.from(selectedQuality, FallbackStrategy.lowerQualityOrHigherThan(Quality.SD)))
                    .build()
                val backRecorder = Recorder.Builder()
                    .setQualitySelector(QualitySelector.from(selectedQuality, FallbackStrategy.lowerQualityOrHigherThan(Quality.SD)))
                    .build()
                val frontVideoUseCase = VideoCapture.withOutput(frontRecorder)
                val backVideoUseCase = VideoCapture.withOutput(backRecorder)

                val frontGroup = UseCaseGroup.Builder()
                    .addUseCase(frontPreviewUseCase).addUseCase(frontImage).addUseCase(frontVideoUseCase).build()
                val backGroup = UseCaseGroup.Builder()
                    .addUseCase(backPreviewUseCase).addUseCase(backImage).addUseCase(backVideoUseCase).build()

                provider.unbindAll()
                val configs = listOf(
                    ConcurrentCamera.SingleCameraConfig(frontInfo, frontGroup, this),
                    ConcurrentCamera.SingleCameraConfig(backInfo, backGroup, this)
                )
                provider.bindToLifecycle(configs)
                frontCapture = frontImage
                backCapture = backImage
                frontVideo = frontVideoUseCase
                backVideo = backVideoUseCase
                showStatus("Front + rear cameras ready. Selected video quality: ${resolution.selectedItem}.")
            } catch (e: Exception) {
                showStatus("Unable to start dual cameras: ${e.localizedMessage ?: "camera error"}")
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun takeBothPhotos() {
        val front = frontCapture
        val back = backCapture
        if (front == null || back == null) { showStatus("Both cameras are not ready."); return }
        val stamp = timestamp()
        var completed = 0
        fun done() {
            completed++
            if (completed == 2) showStatus("Front and rear photos saved to Pictures/M-PRINTS Dual View.")
        }
        capture(front, "FRONT_$stamp", ::done)
        capture(back, "BACK_$stamp", ::done)
    }

    private fun capture(useCase: ImageCapture, name: String, onDone: () -> Unit) {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "$name.jpg")
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= 29) put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/M-PRINTS Dual View")
        }
        val options = ImageCapture.OutputFileOptions.Builder(
            contentResolver, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values
        ).build()
        useCase.takePicture(options, ContextCompat.getMainExecutor(this), object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(output: ImageCapture.OutputFileResults) = onDone()
            override fun onError(exception: ImageCaptureException) {
                showStatus("Photo capture failed: ${exception.message}")
            }
        })
    }

    private fun toggleRecording() {
        if (isRecording) {
            frontRecording?.stop(); backRecording?.stop()
            frontRecording = null; backRecording = null; isRecording = false
            showStatus("Stopping both recordings…")
            return
        }
        val front = frontVideo
        val back = backVideo
        if (front == null || back == null) { showStatus("Both cameras are not ready."); return }
        val stamp = timestamp()
        try {
            frontRecording = startOneRecording(front, "FRONT_$stamp")
            backRecording = startOneRecording(back, "BACK_$stamp")
            isRecording = true
            showStatus("Recording both cameras. Press RECORD BOTH again to stop.")
        } catch (e: Exception) {
            frontRecording?.stop(); backRecording?.stop()
            frontRecording = null; backRecording = null
            isRecording = false
            showStatus("Could not start both recordings: ${e.localizedMessage}")
        }
    }

    private fun startOneRecording(video: VideoCapture<Recorder>, name: String): Recording {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "$name.mp4")
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= 29) put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/M-PRINTS Dual View")
        }
        val output = MediaStoreOutputOptions.Builder(contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
            .setContentValues(values).build()
        var pending = video.output.prepareRecording(this, output)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            pending = pending.withAudioEnabled()
        }
        return pending.start(ContextCompat.getMainExecutor(this)) { event ->
            if (event is VideoRecordEvent.Finalize) {
                if (event.hasError()) showStatus("A camera recording ended with an error: ${event.error}")
                else showStatus("Video saved to Movies/M-PRINTS Dual View.")
            }
        }
    }

    private fun toggleFlash() {
        flashOn = !flashOn
        showStatus(if (flashOn) "Flash will be enabled for the next photo pair (if supported)." else "Flash disabled.")
        if (::provider.isInitialized) startCamera()
    }

    private fun timestamp() = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
    private fun showStatus(message: String) {
        if (::status.isInitialized) status.text = message
    }

    override fun onDestroy() {
        try { frontRecording?.stop(); backRecording?.stop() } catch (_: Exception) {}
        if (::executor.isInitialized) executor.shutdown()
        super.onDestroy()
    }
}
