/*
 * Copyright 2002-2024 the original author or authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.springframework.samples.petclinic.quiz.controller;

import jakarta.validation.Valid;
import net.sourceforge.tess4j.TesseractException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.samples.petclinic.quiz.dto.*;
import org.springframework.samples.petclinic.quiz.service.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;

@RestController
@RequestMapping("/quiz")
@CrossOrigin(origins = "*")
public class QuizController {

    private static final Logger logger = LoggerFactory.getLogger(QuizController.class);

    private final OcrService ocrService;
    private final QuestionGenerationService questionGenerationService;
    private final AnswerValidationService answerValidationService;
    private final QuizSessionService quizSessionService;

    public QuizController(OcrService ocrService,
                         QuestionGenerationService questionGenerationService,
                         AnswerValidationService answerValidationService,
                         QuizSessionService quizSessionService) {
        this.ocrService = ocrService;
        this.questionGenerationService = questionGenerationService;
        this.answerValidationService = answerValidationService;
        this.quizSessionService = quizSessionService;
    }

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<QuizStartResponse> uploadImageAndStartQuiz(
            @RequestParam("image") MultipartFile imageFile,
            @RequestParam(value = "questionCount", defaultValue = "5") int questionCount) {

        logger.info("Received image upload: {}, size: {} bytes", 
                   imageFile.getOriginalFilename(), imageFile.getSize());

        QuizStartResponse response = new QuizStartResponse();

        try {
            String extractedText = ocrService.extractTextFromImage(imageFile);

            if (extractedText == null || extractedText.trim().isEmpty()) {
                response.setMessage("Could not extract any text from the image. Please try with a clearer image.");
                return ResponseEntity.badRequest().body(response);
            }

            List<Question> questions = questionGenerationService.generateQuestions(extractedText, questionCount);

            if (questions.isEmpty()) {
                response.setMessage("Could not generate questions from the extracted text.");
                return ResponseEntity.badRequest().body(response);
            }

            QuizSession session = quizSessionService.createSession();
            session.setExtractedText(extractedText);
            session.setQuestions(questions);
            quizSessionService.updateSession(session);

            Question firstQuestion = session.getCurrentQuestion();
            QuestionResponse firstQuestionResponse = new QuestionResponse(
                firstQuestion.getQuestionNumber(),
                session.getTotalQuestions(),
                firstQuestion.getQuestionText(),
                firstQuestion.getHint()
            );

            response.setSessionId(session.getSessionId());
            response.setExtractedText(extractedText);
            response.setFirstQuestion(firstQuestionResponse);
            response.setTotalQuestions(session.getTotalQuestions());
            response.setMessage("Quiz started successfully!");

            logger.info("Quiz session created: {}, questions: {}", 
                       session.getSessionId(), session.getTotalQuestions());

            return ResponseEntity.ok(response);

        } catch (IOException e) {
            logger.error("Error reading image file: {}", e.getMessage(), e);
            response.setMessage("Error reading image file: " + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);

        } catch (TesseractException e) {
            logger.error("OCR processing error: {}", e.getMessage(), e);
            response.setMessage("Error processing image for text extraction: " + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    @GetMapping("/{sessionId}/question")
    public ResponseEntity<QuestionResponse> getCurrentQuestion(@PathVariable String sessionId) {
        logger.info("Getting current question for session: {}", sessionId);

        return quizSessionService.getSession(sessionId)
            .map(session -> {
                if (session.isCompleted()) {
                    return ResponseEntity.status(HttpStatus.GONE)
                        .<QuestionResponse>body(null);
                }

                Question currentQuestion = session.getCurrentQuestion();
                if (currentQuestion == null) {
                    return ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .<QuestionResponse>body(null);
                }

                QuestionResponse response = new QuestionResponse(
                    currentQuestion.getQuestionNumber(),
                    session.getTotalQuestions(),
                    currentQuestion.getQuestionText(),
                    currentQuestion.getHint()
                );

                return ResponseEntity.ok(response);
            })
            .orElse(ResponseEntity.notFound().build());
    }

    @PostMapping("/{sessionId}/answer")
    public ResponseEntity<AnswerResponse> submitAnswer(
            @PathVariable String sessionId,
            @Valid @RequestBody AnswerRequest answerRequest) {

        logger.info("Received answer for session: {}", sessionId);

        return quizSessionService.getSession(sessionId)
            .map(session -> {
                if (session.isCompleted()) {
                    AnswerResponse response = new AnswerResponse();
                    response.setQuizCompleted(true);
                    response.setFeedback("This quiz has already been completed.");
                    response.setCurrentScore(session.getScore());
                    response.setTotalQuestions(session.getTotalQuestions());
                    return ResponseEntity.ok(response);
                }

                Question currentQuestion = session.getCurrentQuestion();
                if (currentQuestion == null) {
                    return ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .<AnswerResponse>body(null);
                }

                AnswerValidationService.ValidationResult validationResult = 
                    answerValidationService.validateAnswer(
                        currentQuestion.getQuestionText(),
                        currentQuestion.getExpectedAnswer(),
                        answerRequest.getAnswer()
                    );

                if (validationResult.isCorrect()) {
                    session.incrementScore();
                }

                session.moveToNextQuestion();
                quizSessionService.updateSession(session);

                AnswerResponse response = new AnswerResponse();
                response.setCorrect(validationResult.isCorrect());
                response.setFeedback(validationResult.getFeedback());
                response.setCorrectAnswer(currentQuestion.getExpectedAnswer());
                response.setCurrentScore(session.getScore());
                response.setTotalQuestions(session.getTotalQuestions());
                response.setQuizCompleted(session.isCompleted());

                if (!session.isCompleted()) {
                    Question nextQuestion = session.getCurrentQuestion();
                    if (nextQuestion != null) {
                        response.setNextQuestion(new QuestionResponse(
                            nextQuestion.getQuestionNumber(),
                            session.getTotalQuestions(),
                            nextQuestion.getQuestionText(),
                            nextQuestion.getHint()
                        ));
                    }
                }

                logger.info("Answer processed for session: {}, correct: {}, score: {}/{}", 
                           sessionId, validationResult.isCorrect(), 
                           session.getScore(), session.getTotalQuestions());

                return ResponseEntity.ok(response);
            })
            .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/{sessionId}/status")
    public ResponseEntity<QuizStatusResponse> getQuizStatus(@PathVariable String sessionId) {
        logger.info("Getting status for session: {}", sessionId);

        return quizSessionService.getSession(sessionId)
            .map(session -> {
                QuizStatusResponse response = new QuizStatusResponse();
                response.setSessionId(session.getSessionId());
                response.setCurrentQuestionNumber(session.getCurrentQuestionIndex() + 1);
                response.setTotalQuestions(session.getTotalQuestions());
                response.setScore(session.getScore());
                response.setCompleted(session.isCompleted());
                response.setExtractedText(session.getExtractedText());

                return ResponseEntity.ok(response);
            })
            .orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{sessionId}")
    public ResponseEntity<Void> deleteSession(@PathVariable String sessionId) {
        logger.info("Deleting session: {}", sessionId);

        if (quizSessionService.sessionExists(sessionId)) {
            quizSessionService.deleteSession(sessionId);
            return ResponseEntity.noContent().build();
        }

        return ResponseEntity.notFound().build();
    }
}
