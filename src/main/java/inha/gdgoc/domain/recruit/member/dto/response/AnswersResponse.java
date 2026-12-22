package inha.gdgoc.domain.recruit.member.dto.response;

import com.fasterxml.jackson.databind.ObjectMapper;
import inha.gdgoc.domain.recruit.member.entity.Answer;
import java.util.List;
import java.util.function.UnaryOperator;

public record AnswersResponse(
        List<AnswerResponse> answers
) {
    public static AnswersResponse from(List<Answer> entities, ObjectMapper objectMapper, UnaryOperator<String> fileUrlSigner) {
        return new AnswersResponse(
                entities.stream()
                        .map(a -> AnswerResponse.from(a, objectMapper, fileUrlSigner))
                        .toList()
        );
    }
}