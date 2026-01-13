package com.petclinic.quiz.ui

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.petclinic.quiz.R
import com.petclinic.quiz.databinding.ActivityResultBinding
import com.petclinic.quiz.speech.TextToSpeechManager

class ResultActivity : AppCompatActivity() {

    private lateinit var binding: ActivityResultBinding
    private var textToSpeechManager: TextToSpeechManager? = null

    companion object {
        const val EXTRA_SCORE = "score"
        const val EXTRA_TOTAL = "total"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityResultBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val score = intent.getIntExtra(EXTRA_SCORE, 0)
        val total = intent.getIntExtra(EXTRA_TOTAL, 5)

        initializeTTS()
        displayResults(score, total)
        setupUI()
    }

    private fun initializeTTS() {
        textToSpeechManager = TextToSpeechManager(this) { initialized ->
            if (initialized) {
                speakResults()
            }
        }
    }

    private fun displayResults(score: Int, total: Int) {
        val percentage = if (total > 0) (score * 100) / total else 0

        binding.tvPercentage.text = getString(R.string.percentage_text, percentage)
        binding.tvScore.text = getString(R.string.score_text, score, total)

        val (message, color) = when {
            percentage >= 80 -> "Excellent! You did amazing!" to R.color.correct_green
            percentage >= 60 -> "Good job! Keep practicing!" to R.color.primary
            percentage >= 40 -> "Not bad! Room for improvement." to R.color.warning
            else -> "Keep trying! Practice makes perfect." to R.color.incorrect_red
        }

        binding.tvMessage.text = message
        binding.tvPercentage.setTextColor(ContextCompat.getColor(this, color))
    }

    private fun speakResults() {
        val score = intent.getIntExtra(EXTRA_SCORE, 0)
        val total = intent.getIntExtra(EXTRA_TOTAL, 5)
        val percentage = if (total > 0) (score * 100) / total else 0

        val message = when {
            percentage >= 80 -> "Congratulations! You scored $score out of $total. Excellent work!"
            percentage >= 60 -> "Good job! You scored $score out of $total. Keep it up!"
            percentage >= 40 -> "You scored $score out of $total. Not bad, but there's room for improvement."
            else -> "You scored $score out of $total. Keep practicing and you'll do better next time!"
        }

        textToSpeechManager?.speak(message)
    }

    private fun setupUI() {
        binding.btnNewQuiz.setOnClickListener {
            val intent = Intent(this, MainActivity::class.java)
            intent.flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
            startActivity(intent)
            finish()
        }

        binding.btnExit.setOnClickListener {
            finishAffinity()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        textToSpeechManager?.shutdown()
    }
}
