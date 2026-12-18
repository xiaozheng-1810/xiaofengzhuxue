package com.xiaofengzhuxue.ai.service;

import com.xiaofengzhuxue.ai.dto.AiDto.Question;
import com.xiaofengzhuxue.identity.service.SessionPrincipal;
import java.io.IOException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

public interface AssistantService {
    SseEmitter ask(SessionPrincipal actor, Question request) throws IOException;
}
