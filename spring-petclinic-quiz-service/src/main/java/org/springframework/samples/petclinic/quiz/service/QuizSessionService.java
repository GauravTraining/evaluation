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
import org.springframework.samples.petclinic.quiz.dto.QuizSession;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class QuizSessionService {

    private static final Logger logger = LoggerFactory.getLogger(QuizSessionService.class);

    private final Map<String, QuizSession> sessions = new ConcurrentHashMap<>();

    public QuizSession createSession() {
        QuizSession session = new QuizSession();
        sessions.put(session.getSessionId(), session);
        logger.info("Created new quiz session: {}", session.getSessionId());
        return session;
    }

    public Optional<QuizSession> getSession(String sessionId) {
        return Optional.ofNullable(sessions.get(sessionId));
    }

    public void updateSession(QuizSession session) {
        sessions.put(session.getSessionId(), session);
        logger.debug("Updated session: {}", session.getSessionId());
    }

    public void deleteSession(String sessionId) {
        sessions.remove(sessionId);
        logger.info("Deleted session: {}", sessionId);
    }

    public boolean sessionExists(String sessionId) {
        return sessions.containsKey(sessionId);
    }
}
