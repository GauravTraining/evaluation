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
package org.springframework.samples.petclinic.quiz.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.samples.petclinic.quiz.dto.Question;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class QuestionGenerationService {

    private static final Logger logger = LoggerFactory.getLogger(QuestionGenerationService.class);

    private final ChatClient chatClient;
    private final ObjectMapper objectMapper;

    @Value("${quiz.questions.count:5}")
    private int defaultQuestionCount;

    public QuestionGenerationService(ChatClient.Builder chatClientBuilder) {
        this.chatClient = chatClientBuilder.build();
        this.objectMapper = new ObjectMapper();
    }

    public List<Question> generateQuestions(String extractedText, int questionCount) {
        logger.info("Generating {} questions from extracted text", questionCount);

        String prompt = String.format("""
            Based on the following text, generate exactly %d quiz questions with answers.
            The questions should test comprehension of the content.
            
            Text:
            %s
            
            Return the response as a JSON array with the following format:
            [
                {
                    "questionNumber": 1,
                    "questionText": "What is...?",
                    "expectedAnswer": "The answer is...",
                    "hint": "Think about..."
                }
            ]
            
            Only return the JSON array, no other text.
            """, questionCount, extractedText);

        try {
            String response = chatClient.prompt()
                .user(prompt)
                .call()
                .content();

            logger.debug("AI Response: {}", response);

            String jsonContent = extractJsonFromResponse(response);
            List<Question> questions = objectMapper.readValue(jsonContent, new TypeReference<List<Question>>() {});

            logger.info("Successfully generated {} questions", questions.size());
            return questions;

        } catch (Exception e) {
            logger.error("Error generating questions: {}", e.getMessage(), e);
            return generateFallbackQuestions(extractedText, questionCount);
        }
    }

    public List<Question> generateQuestions(String extractedText) {
        return generateQuestions(extractedText, defaultQuestionCount);
    }

    private String extractJsonFromResponse(String response) {
        int startIndex = response.indexOf('[');
        int endIndex = response.lastIndexOf(']');
        if (startIndex != -1 && endIndex != -1 && endIndex > startIndex) {
            return response.substring(startIndex, endIndex + 1);
        }
        return response;
    }

    private List<Question> generateFallbackQuestions(String extractedText, int count) {
        logger.warn("Using fallback question generation");
        List<Question> questions = new ArrayList<>();

        String[] sentences = extractedText.split("[.!?]");
        int questionNum = 1;

        for (String sentence : sentences) {
            if (questionNum > count) break;
            sentence = sentence.trim();
            if (sentence.length() > 20) {
                Question q = new Question();
                q.setQuestionNumber(questionNum);
                q.setQuestionText("What does the text say about: \"" + truncate(sentence, 50) + "...\"?");
                q.setExpectedAnswer(sentence);
                q.setHint("Look for information related to this topic in the text.");
                questions.add(q);
                questionNum++;
            }
        }

        if (questions.isEmpty()) {
            Question q = new Question();
            q.setQuestionNumber(1);
            q.setQuestionText("What is the main topic of the text?");
            q.setExpectedAnswer("The text discusses: " + truncate(extractedText, 100));
            q.setHint("Consider the overall theme of the content.");
            questions.add(q);
        }

        return questions;
    }

    private String truncate(String text, int maxLength) {
        if (text.length() <= maxLength) {
            return text;
        }
        return text.substring(0, maxLength);
    }
}
