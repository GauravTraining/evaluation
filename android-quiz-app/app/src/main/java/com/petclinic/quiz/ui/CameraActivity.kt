package com.petclinic.quiz.ui

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.petclinic.quiz.R
import com.petclinic.quiz.databinding.ActivityCameraBinding
import com.petclinic.quiz.network.RetrofitClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class CameraActivity : AppCompatActivity() {

    private lateinit var binding: ActivityCameraBinding
    private var imageCapture: ImageCapture? = null
    private lateinit var cameraExecutor: ExecutorService
    private var capturedImageFile: File? = null

    companion object {
        private const val TAG = "CameraActivity"
        private const val FILENAME_FORMAT = "yyyy-MM-dd-HH-mm-ss-SSS"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityCameraBinding.inflate(layoutInflater)
        setContentView(binding.root)

        cameraExecutor = Executors.newSingleThreadExecutor()

        startCamera()
        setupUI()
    }

    private fun setupUI() {
        binding.btnCapture.setOnClickListener {
            takePhoto()
        }

        binding.btnRetake.setOnClickListener {
            showCameraPreview()
        }

        binding.btnUsePhoto.setOnClickListener {
            capturedImageFile?.let { file ->
                uploadImageAndStartQuiz(file)
            }
        }
    }

    private fun startCamera() {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(this)

        cameraProviderFuture.addListener({
            val cameraProvider: ProcessCameraProvider = cameraProviderFuture.get()

            val preview = Preview.Builder()
                .build()
                .also {
                    it.setSurfaceProvider(binding.previewView.surfaceProvider)
                }

            imageCapture = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                .build()

            val cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA

            try {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    this, cameraSelector, preview, imageCapture
                )
            } catch (exc: Exception) {
                Log.e(TAG, "Use case binding failed", exc)
                Toast.makeText(this, getString(R.string.camera_error), Toast.LENGTH_SHORT).show()
            }

        }, ContextCompat.getMainExecutor(this))
    }

    private fun takePhoto() {
        val imageCapture = imageCapture ?: return

        val name = SimpleDateFormat(FILENAME_FORMAT, Locale.US)
            .format(System.currentTimeMillis())
        val photoFile = File(cacheDir, "$name.jpg")

        val outputOptions = ImageCapture.OutputFileOptions.Builder(photoFile).build()

        imageCapture.takePicture(
            outputOptions,
            ContextCompat.getMainExecutor(this),
            object : ImageCapture.OnImageSavedCallback {
                override fun onError(exc: ImageCaptureException) {
                    Log.e(TAG, "Photo capture failed: ${exc.message}", exc)
                    Toast.makeText(
                        this@CameraActivity,
                        "Photo capture failed",
                        Toast.LENGTH_SHORT
                    ).show()
                }

                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    capturedImageFile = photoFile
                    showCapturedImage(photoFile)
                }
            }
        )
    }

    private fun showCapturedImage(file: File) {
        val bitmap = BitmapFactory.decodeFile(file.absolutePath)
        binding.ivCapturedImage.setImageBitmap(bitmap)
        binding.ivCapturedImage.visibility = View.VISIBLE
        binding.previewView.visibility = View.GONE
        binding.btnCapture.visibility = View.GONE
        binding.btnRetake.visibility = View.VISIBLE
        binding.btnUsePhoto.visibility = View.VISIBLE
    }

    private fun showCameraPreview() {
        binding.ivCapturedImage.visibility = View.GONE
        binding.previewView.visibility = View.VISIBLE
        binding.btnCapture.visibility = View.VISIBLE
        binding.btnRetake.visibility = View.GONE
        binding.btnUsePhoto.visibility = View.GONE
        capturedImageFile?.delete()
        capturedImageFile = null
    }

    private fun uploadImageAndStartQuiz(file: File) {
        showLoading(true)
        binding.tvStatus.text = getString(R.string.processing)
        binding.tvStatus.visibility = View.VISIBLE

        lifecycleScope.launch {
            try {
                val compressedFile = compressImage(file)
                
                val requestBody = compressedFile.asRequestBody("image/jpeg".toMediaTypeOrNull())
                val imagePart = MultipartBody.Part.createFormData("image", compressedFile.name, requestBody)

                val response = withContext(Dispatchers.IO) {
                    RetrofitClient.quizApiService.uploadImageAndStartQuiz(imagePart)
                }

                if (response.isSuccessful && response.body() != null) {
                    val quizResponse = response.body()!!
                    if (quizResponse.sessionId != null && quizResponse.firstQuestion != null) {
                        startQuizActivity(
                            quizResponse.sessionId,
                            quizResponse.firstQuestion.questionText ?: "",
                            quizResponse.firstQuestion.hint,
                            quizResponse.firstQuestion.questionNumber,
                            quizResponse.totalQuestions
                        )
                    } else {
                        showError(quizResponse.message ?: getString(R.string.error_no_text))
                    }
                } else {
                    showError(getString(R.string.error_upload))
                }
            } catch (e: Exception) {
                Log.e(TAG, "Upload failed", e)
                showError(getString(R.string.error_network))
            } finally {
                showLoading(false)
            }
        }
    }

    private suspend fun compressImage(file: File): File = withContext(Dispatchers.IO) {
        val bitmap = BitmapFactory.decodeFile(file.absolutePath)
        val maxSize = 1024
        val ratio = minOf(maxSize.toFloat() / bitmap.width, maxSize.toFloat() / bitmap.height, 1f)
        val newWidth = (bitmap.width * ratio).toInt()
        val newHeight = (bitmap.height * ratio).toInt()
        
        val scaledBitmap = Bitmap.createScaledBitmap(bitmap, newWidth, newHeight, true)
        
        val compressedFile = File(cacheDir, "compressed_${file.name}")
        FileOutputStream(compressedFile).use { out ->
            scaledBitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
        }
        
        compressedFile
    }

    private fun startQuizActivity(
        sessionId: String,
        questionText: String,
        hint: String?,
        questionNumber: Int,
        totalQuestions: Int
    ) {
        val intent = Intent(this, QuizActivity::class.java).apply {
            putExtra(QuizActivity.EXTRA_SESSION_ID, sessionId)
            putExtra(QuizActivity.EXTRA_QUESTION_TEXT, questionText)
            putExtra(QuizActivity.EXTRA_HINT, hint)
            putExtra(QuizActivity.EXTRA_QUESTION_NUMBER, questionNumber)
            putExtra(QuizActivity.EXTRA_TOTAL_QUESTIONS, totalQuestions)
        }
        startActivity(intent)
        finish()
    }

    private fun showLoading(show: Boolean) {
        binding.progressBar.visibility = if (show) View.VISIBLE else View.GONE
        binding.btnRetake.isEnabled = !show
        binding.btnUsePhoto.isEnabled = !show
        if (!show) {
            binding.tvStatus.visibility = View.GONE
        }
    }

    private fun showError(message: String) {
        binding.tvStatus.visibility = View.GONE
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    override fun onDestroy() {
        super.onDestroy()
        cameraExecutor.shutdown()
    }
}
