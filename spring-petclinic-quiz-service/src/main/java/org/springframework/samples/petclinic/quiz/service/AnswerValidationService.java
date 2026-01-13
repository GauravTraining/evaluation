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

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;

@Service
public class AnswerValidationService {

    private static final Logger logger = LoggerFactory.getLogger(AnswerValidationService.class);

    private final ChatClient chatClient;

    public AnswerValidationService(ChatClient.Builder chatClientBuilder) {
        this.chatClient = chatClientBuilder.build();
    }

    public ValidationResult validateAnswer(String question, String expectedAnswer, String userAnswer) {
        logger.info("Validating answer for question: {}", question);

        String prompt = String.format("""
            You are evaluating a quiz answer. Compare the user's answer to the expected answer.
            Be lenient with minor spelling mistakes, different phrasing, or partial answers that capture the main idea.
            
            Question: %s
            Expected Answer: %s
            User's Answer: %s
            
            Respond with exactly this JSON format (no other text):
            {
                "correct": true/false,
                "feedback": "Your explanation of why the answer is correct or incorrect"
            }
            """, question, expectedAnswer, userAnswer);

        try {
            String response = chatClient.prompt()
                .user(prompt)
                .call()
                .content();

            logger.debug("AI Validation Response: {}", response);

            return parseValidationResponse(response, expectedAnswer);

        } catch (Exception e) {
            logger.error("Error validating answer with AI: {}", e.getMessage(), e);
            return fallbackValidation(expectedAnswer, userAnswer);
        }
    }

    private ValidationResult parseValidationResponse(String response, String expectedAnswer) {
        try {
            String jsonContent = extractJsonFromResponse(response);

            boolean correct = jsonContent.toLowerCase().contains("\"correct\": true") ||
                             jsonContent.toLowerCase().contains("\"correct\":true");

            String feedback = extractFeedback(jsonContent);

            return new ValidationResult(correct, feedback);

        } catch (Exception e) {
            logger.warn("Could not parse AI response, using fallback");
            return new ValidationResult(false, "Could not validate answer. Expected: " + expectedAnswer);
        }
    }

    private String extractJsonFromResponse(String response) {
        int startIndex = response.indexOf('{');
        int endIndex = response.lastIndexOf('}');
        if (startIndex != -1 && endIndex != -1 && endIndex > startIndex) {
            return response.substring(startIndex, endIndex + 1);
        }
        return response;
    }

    private String extractFeedback(String json) {
        int feedbackStart = json.indexOf("\"feedback\"");
        if (feedbackStart == -1) return "Answer evaluated.";

        int colonIndex = json.indexOf(":", feedbackStart);
        if (colonIndex == -1) return "Answer evaluated.";

        int quoteStart = json.indexOf("\"", colonIndex);
        if (quoteStart == -1) return "Answer evaluated.";

        int quoteEnd = json.indexOf("\"", quoteStart + 1);
        while (quoteEnd != -1 && json.charAt(quoteEnd - 1) == '\\') {
            quoteEnd = json.indexOf("\"", quoteEnd + 1);
        }

        if (quoteEnd == -1) return "Answer evaluated.";

        return json.substring(quoteStart + 1, quoteEnd).replace("\\\"", "\"");
    }

    private ValidationResult fallbackValidation(String expectedAnswer, String userAnswer) {
        String normalizedExpected = normalizeText(expectedAnswer);
        String normalizedUser = normalizeText(userAnswer);

        boolean correct = normalizedExpected.contains(normalizedUser) ||
                         normalizedUser.contains(normalizedExpected) ||
                         calculateSimilarity(normalizedExpected, normalizedUser) > 0.6;

        String feedback = correct ?
            "Your answer matches the expected response." :
            "Your answer doesn't quite match. The expected answer was: " + expectedAnswer;

        return new ValidationResult(correct, feedback);
    }

    private String normalizeText(String text) {
        return text.toLowerCase()
                   .replaceAll("[^a-z0-9\\s]", "")
                   .replaceAll("\\s+", " ")
                   .trim();
    }

    private double calculateSimilarity(String s1, String s2) {
        String[] words1 = s1.split("\\s+");
        String[] words2 = s2.split("\\s+");

        int matches = 0;
        for (String w1 : words1) {
            for (String w2 : words2) {
                if (w1.equals(w2) || (w1.length() > 3 && w2.contains(w1)) || (w2.length() > 3 && w1.contains(w2))) {
                    matches++;
                    break;
                }
            }
        }

        return (double) matches / Math.max(words1.length, words2.length);
    }

    public static class ValidationResult {
        private final boolean correct;
        private final String feedback;

        public ValidationResult(boolean correct, String feedback) {
            this.correct = correct;
            this.feedback = feedback;
        }

        public boolean isCorrect() {
            return correct;
        }

        public String getFeedback() {
            return feedback;
        }
    }
}
