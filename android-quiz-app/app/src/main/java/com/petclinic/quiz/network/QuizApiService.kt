package com.petclinic.quiz.network

import com.petclinic.quiz.network.model.*
import okhttp3.MultipartBody
import retrofit2.Response
import retrofit2.http.*

interface QuizApiService {

    @Multipart
    @POST("quiz/upload")
    suspend fun uploadImageAndStartQuiz(
        @Part image: MultipartBody.Part,
        @Query("questionCount") questionCount: Int = 5
    ): Response<QuizStartResponse>

    @GET("quiz/{sessionId}/question")
    suspend fun getCurrentQuestion(
        @Path("sessionId") sessionId: String
    ): Response<QuestionResponse>

    @POST("quiz/{sessionId}/answer")
    suspend fun submitAnswer(
        @Path("sessionId") sessionId: String,
        @Body answerRequest: AnswerRequest
    ): Response<AnswerResponse>

    @GET("quiz/{sessionId}/status")
    suspend fun getQuizStatus(
        @Path("sessionId") sessionId: String
    ): Response<QuizStatusResponse>

    @DELETE("quiz/{sessionId}")
    suspend fun deleteSession(
        @Path("sessionId") sessionId: String
    ): Response<Unit>
}
