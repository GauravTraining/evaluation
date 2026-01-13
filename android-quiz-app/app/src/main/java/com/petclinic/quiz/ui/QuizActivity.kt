package com.petclinic.quiz.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.petclinic.quiz.R
import com.petclinic.quiz.databinding.ActivityQuizBinding
import com.petclinic.quiz.network.RetrofitClient
import com.petclinic.quiz.network.model.AnswerRequest
import com.petclinic.quiz.network.model.QuestionResponse
import com.petclinic.quiz.speech.SpeechRecognitionManager
import com.petclinic.quiz.speech.TextToSpeechManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class QuizActivity : AppCompatActivity(), SpeechRecognitionManager.SpeechRecognitionListener {

    private lateinit var binding: ActivityQuizBinding
    private var textToSpeechManager: TextToSpeechManager? = null
    private var speechRecognitionManager: SpeechRecognitionManager? = null

    private var sessionId: String = ""
    private var currentQuestionText: String = ""
    private var currentHint: String? = null
    private var currentQuestionNumber: Int = 1
    private var totalQuestions: Int = 5
    private var currentScore: Int = 0
    private var userAnswer: String = ""
    private var isRecording: Boolean = false
    private var showingFeedback: Boolean = false

    companion object {
        private const val TAG = "QuizActivity"
        const val EXTRA_SESSION_ID = "session_id"
        const val EXTRA_QUESTION_TEXT = "question_text"
        const val EXTRA_HINT = "hint"
        const val EXTRA_QUESTION_NUMBER = "question_number"
        const val EXTRA_TOTAL_QUESTIONS = "total_questions"
    }

    private val audioPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            startRecording()
        } else {
            Toast.makeText(
                this,
                getString(R.string.audio_permission_required),
                Toast.LENGTH_LONG
            ).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityQuizBinding.inflate(layoutInflater)
        setContentView(binding.root)

        extractIntentData()
        initializeSpeechServices()
        setupUI()
        displayQuestion()
    }

    private fun extractIntentData() {
        sessionId = intent.getStringExtra(EXTRA_SESSION_ID) ?: ""
        currentQuestionText = intent.getStringExtra(EXTRA_QUESTION_TEXT) ?: ""
        currentHint = intent.getStringExtra(EXTRA_HINT)
        currentQuestionNumber = intent.getIntExtra(EXTRA_QUESTION_NUMBER, 1)
        totalQuestions = intent.getIntExtra(EXTRA_TOTAL_QUESTIONS, 5)
    }

    private fun initializeSpeechServices() {
        textToSpeechManager = TextToSpeechManager(this) { initialized ->
            if (!initialized) {
                Toast.makeText(this, getString(R.string.error_tts), Toast.LENGTH_SHORT).show()
            }
        }

        if (SpeechRecognitionManager(this, this).isAvailable()) {
            speechRecognitionManager = SpeechRecognitionManager(this, this)
        } else {
            Toast.makeText(this, getString(R.string.error_speech_recognition), Toast.LENGTH_SHORT).show()
        }
    }

    private fun setupUI() {
        binding.btnSpeakQuestion.setOnClickListener {
            speakQuestion()
        }

        binding.btnRecordAnswer.setOnClickListener {
            if (isRecording) {
                stopRecording()
            } else {
                checkAudioPermissionAndRecord()
            }
        }

        binding.btnSubmit.setOnClickListener {
            if (showingFeedback) {
                moveToNextQuestion()
            } else {
                submitAnswer()
            }
        }
    }

    private fun displayQuestion() {
        binding.tvQuestionNumber.text = getString(R.string.question_label, currentQuestionNumber, totalQuestions)
        binding.tvQuestion.text = currentQuestionText
        binding.tvScore.text = "Score: $currentScore/$totalQuestions"

        val progress = (currentQuestionNumber * 100) / totalQuestions
        binding.progressQuiz.progress = progress

        if (!currentHint.isNullOrEmpty()) {
            binding.tvHint.text = currentHint
            binding.tvHint.visibility = View.VISIBLE
        } else {
            binding.tvHint.visibility = View.GONE
        }

        binding.cardAnswer.visibility = View.VISIBLE
        binding.cardFeedback.visibility = View.GONE
        binding.tvAnswer.text = ""
        userAnswer = ""
        showingFeedback = false
        binding.btnSubmit.text = getString(R.string.btn_submit_answer)
    }

    private fun speakQuestion() {
        textToSpeechManager?.speak(currentQuestionText)
    }

    private fun checkAudioPermissionAndRecord() {
        when {
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED -> {
                startRecording()
            }
            shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO) -> {
                Toast.makeText(
                    this,
                    getString(R.string.audio_permission_required),
                    Toast.LENGTH_LONG
                ).show()
                audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
            else -> {
                audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    private fun startRecording() {
        speechRecognitionManager?.startListening()
        isRecording = true
        updateRecordingUI(true)
    }

    private fun stopRecording() {
        speechRecognitionManager?.stopListening()
        isRecording = false
        updateRecordingUI(false)
    }

    private fun updateRecordingUI(recording: Boolean) {
        if (recording) {
            binding.btnRecordAnswer.setIconResource(R.drawable.ic_mic)
            binding.btnRecordAnswer.setBackgroundColor(ContextCompat.getColor(this, R.color.recording_red))
            binding.tvRecordingStatus.text = getString(R.string.listening)
            binding.tvRecordingStatus.visibility = View.VISIBLE
        } else {
            binding.btnRecordAnswer.setIconResource(R.drawable.ic_mic)
            binding.btnRecordAnswer.setBackgroundColor(ContextCompat.getColor(this, R.color.primary))
            binding.tvRecordingStatus.visibility = View.GONE
        }
    }

    private fun submitAnswer() {
        if (userAnswer.isBlank()) {
            Toast.makeText(this, "Please record your answer first", Toast.LENGTH_SHORT).show()
            return
        }

        showLoading(true)

        lifecycleScope.launch {
            try {
                val response = withContext(Dispatchers.IO) {
                    RetrofitClient.quizApiService.submitAnswer(
                        sessionId,
                        AnswerRequest(userAnswer)
                    )
                }

                if (response.isSuccessful && response.body() != null) {
                    val answerResponse = response.body()!!
                    currentScore = answerResponse.currentScore
                    showFeedback(
                        answerResponse.correct,
                        answerResponse.feedback ?: "",
                        answerResponse.correctAnswer,
                        answerResponse.nextQuestion,
                        answerResponse.quizCompleted
                    )
                } else {
                    showError(getString(R.string.error_server))
                }
            } catch (e: Exception) {
                Log.e(TAG, "Submit answer failed", e)
                showError(getString(R.string.error_network))
            } finally {
                showLoading(false)
            }
        }
    }

    private fun showFeedback(
        correct: Boolean,
        feedback: String,
        correctAnswer: String?,
        nextQuestion: QuestionResponse?,
        quizCompleted: Boolean
    ) {
        showingFeedback = true
        binding.cardAnswer.visibility = View.GONE
        binding.cardFeedback.visibility = View.VISIBLE

        if (correct) {
            binding.tvFeedbackTitle.text = getString(R.string.correct_answer)
            binding.tvFeedbackTitle.setTextColor(ContextCompat.getColor(this, R.color.correct_green))
        } else {
            binding.tvFeedbackTitle.text = getString(R.string.incorrect_answer)
            binding.tvFeedbackTitle.setTextColor(ContextCompat.getColor(this, R.color.incorrect_red))
        }

        binding.tvFeedback.text = feedback
        binding.tvScore.text = "Score: $currentScore/$totalQuestions"

        if (!correct && !correctAnswer.isNullOrEmpty()) {
            binding.tvCorrectAnswer.text = "Expected answer: $correctAnswer"
            binding.tvCorrectAnswer.visibility = View.VISIBLE
        } else {
            binding.tvCorrectAnswer.visibility = View.GONE
        }

        textToSpeechManager?.speak(if (correct) "Correct! $feedback" else "Incorrect. $feedback")

        if (quizCompleted) {
            binding.btnSubmit.text = "View Results"
        } else {
            binding.btnSubmit.text = getString(R.string.btn_next_question)
            nextQuestion?.let {
                currentQuestionText = it.questionText ?: ""
                currentHint = it.hint
                currentQuestionNumber = it.questionNumber
            }
        }
    }

    private fun moveToNextQuestion() {
        if (currentQuestionNumber > totalQuestions || binding.btnSubmit.text == "View Results") {
            navigateToResults()
        } else {
            displayQuestion()
        }
    }

    private fun navigateToResults() {
        val intent = Intent(this, ResultActivity::class.java).apply {
            putExtra(ResultActivity.EXTRA_SCORE, currentScore)
            putExtra(ResultActivity.EXTRA_TOTAL, totalQuestions)
        }
        startActivity(intent)
        finish()
    }

    private fun showLoading(show: Boolean) {
        binding.progressBar.visibility = if (show) View.VISIBLE else View.GONE
        binding.btnSubmit.isEnabled = !show
        binding.btnRecordAnswer.isEnabled = !show
        binding.btnSpeakQuestion.isEnabled = !show
    }

    private fun showError(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    override fun onReadyForSpeech() {
        Log.d(TAG, "Ready for speech")
    }

    override fun onBeginningOfSpeech() {
        Log.d(TAG, "Beginning of speech")
    }

    override fun onEndOfSpeech() {
        Log.d(TAG, "End of speech")
        isRecording = false
        updateRecordingUI(false)
    }

    override fun onResults(results: List<String>) {
        if (results.isNotEmpty()) {
            userAnswer = results[0]
            binding.tvAnswer.text = userAnswer
        }
    }

    override fun onPartialResults(partialResults: List<String>) {
        if (partialResults.isNotEmpty()) {
            binding.tvAnswer.text = partialResults[0]
        }
    }

    override fun onError(errorCode: Int, errorMessage: String) {
        Log.e(TAG, "Speech recognition error: $errorMessage")
        isRecording = false
        updateRecordingUI(false)
        if (errorCode != 7) {
            Toast.makeText(this, errorMessage, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        textToSpeechManager?.shutdown()
        speechRecognitionManager?.destroy()
    }
}
