package com.petclinic.quiz.network.model

import com.google.gson.annotations.SerializedName

data class QuizStartResponse(
    @SerializedName("sessionId") val sessionId: String?,
    @SerializedName("extractedText") val extractedText: String?,
    @SerializedName("firstQuestion") val firstQuestion: QuestionResponse?,
    @SerializedName("totalQuestions") val totalQuestions: Int,
    @SerializedName("message") val message: String?
)

data class QuestionResponse(
    @SerializedName("questionNumber") val questionNumber: Int,
    @SerializedName("totalQuestions") val totalQuestions: Int,
    @SerializedName("questionText") val questionText: String?,
    @SerializedName("hint") val hint: String?
)

data class AnswerRequest(
    @SerializedName("answer") val answer: String
)

data class AnswerResponse(
    @SerializedName("correct") val correct: Boolean,
    @SerializedName("feedback") val feedback: String?,
    @SerializedName("correctAnswer") val correctAnswer: String?,
    @SerializedName("nextQuestion") val nextQuestion: QuestionResponse?,
    @SerializedName("quizCompleted") val quizCompleted: Boolean,
    @SerializedName("currentScore") val currentScore: Int,
    @SerializedName("totalQuestions") val totalQuestions: Int
)

data class QuizStatusResponse(
    @SerializedName("sessionId") val sessionId: String?,
    @SerializedName("currentQuestionNumber") val currentQuestionNumber: Int,
    @SerializedName("totalQuestions") val totalQuestions: Int,
    @SerializedName("score") val score: Int,
    @SerializedName("completed") val completed: Boolean,
    @SerializedName("extractedText") val extractedText: String?
)
